"""DoclingParser — 主路径；通过 lazy import 避免 worker 冷启动成本。

实现将 DoclingDocument 模型映射到统一 DocumentParseResult 契约，
不暴露 Docling 私有对象到下游（spec §7.1）。
"""
from __future__ import annotations

import io
import logging
from typing import TYPE_CHECKING

from app.parser.models import (
    DocumentParseResult,
    ParsedFigure,
    ParsedFormula,
    ParsedPage,
    ParsedParagraph,
    ParsedTable,
)

if TYPE_CHECKING:
    pass  # docling 私有类型不在运行期导入；测试用 mock 隔离 docling

logger = logging.getLogger(__name__)


def _import_docling():
    """Lazy import; raises ImportError if docling is not installed (caller wraps)."""
    from docling.document_converter import DocumentConverter
    return DocumentConverter()


class DoclingParser:
    def __init__(self, device: str = "cpu") -> None:
        self._device = device
        self._converter = None  # lazy

    def _get_converter(self):
        if self._converter is None:
            logger.info("docling: loading model weights on device=%s", self._device)
            try:
                self._converter = _import_docling()
            except ImportError as exc:
                raise RuntimeError(f"docling_unavailable: {exc}") from exc
        return self._converter

    def parse(self, content: bytes) -> DocumentParseResult:
        if not content.startswith(b"%PDF"):
            raise ValueError("input is not a PDF")
        converter = self._get_converter()
        result = converter.convert(io.BytesIO(content))
        doc = result.document
        pages: list[ParsedPage] = []
        paragraphs: list[ParsedParagraph] = []
        figures: list[ParsedFigure] = []
        tables: list[ParsedTable] = []
        formulas: list[ParsedFormula] = []
        for page in doc.pages:
            page_no = int(page.page_no)
            text_chunks: list[str] = []
            for idx, t in enumerate(getattr(page, "texts", []) or []):
                para_text = (getattr(t, "text", "") or "").strip()
                if not para_text:
                    continue
                paragraphs.append(
                    ParsedParagraph(
                        page_no=page_no,
                        paragraph_index=idx,
                        text=para_text,
                        location=None,
                        block_type="TEXT",
                    )
                )
                text_chunks.append(para_text)
            for idx, fig in enumerate(getattr(page, "figures", []) or [], start=1):
                figures.append(
                    ParsedFigure(
                        figure_no=idx,
                        caption=_caption_of(fig),
                        page_no=page_no,
                        bbox=_bbox(getattr(fig, "bbox", None)),
                    )
                )
            for idx, tab in enumerate(getattr(page, "tables", []) or [], start=1):
                rows = _table_rows(tab)
                tables.append(
                    ParsedTable(
                        table_no=idx,
                        caption=_caption_of(tab),
                        page_no=page_no,
                        bbox=_bbox(getattr(tab, "bbox", None)),
                        rows=rows,
                    )
                )
            for idx, fml in enumerate(getattr(page, "formulas", []) or [], start=1):
                latex = getattr(fml, "latex", None) or None
                formulas.append(
                    ParsedFormula(
                        formula_no=idx,
                        page_no=page_no,
                        bbox=_bbox(getattr(fml, "bbox", None)),
                        latex=latex,
                        display_mode="display" if (latex and "\\" in latex) else "inline",
                    )
                )
            pages.append(ParsedPage(page_no=page_no, text="\n\n".join(text_chunks)))

        # 质量评分
        if tables and any(_row_health(t.rows) < 0.6 for t in tables):
            parse_quality = "WARN"
        elif not paragraphs:
            parse_quality = "LOW"
        else:
            parse_quality = "OK"

        return DocumentParseResult(
            page_count=len(pages),
            paragraph_count=len(paragraphs),
            pages=pages,
            paragraphs=paragraphs,
            parse_quality=parse_quality,
            tables=tuple(tables),
            formulas=tuple(formulas),
            figures=tuple(figures),
            parser_used="DOCLING",
            tables_confidence=_table_confidence(tables) if tables else None,
            formula_extraction_rate=_formula_rate(formulas) if formulas else None,
        )


def _bbox(bbox) -> tuple[float, float, float, float]:
    if bbox is None:
        return (0.0, 0.0, 0.0, 0.0)
    try:
        return (
            float(bbox.l),
            float(bbox.t),
            float(bbox.r),
            float(bbox.b),
        )
    except Exception:
        return (0.0, 0.0, 0.0, 0.0)


def _caption_of(node) -> str:
    cap = getattr(node, "caption", None)
    if cap is None:
        return ""
    try:
        return (cap.text if hasattr(cap, "text") else str(cap)).strip()
    except Exception:
        return ""


def _table_rows(table) -> tuple[tuple[str, ...], ...]:
    """Convert Docling table to rows. Returns () if export fails."""
    try:
        df = table.export_to_dataframe()
        rows = df.to_records(index=False).tolist()
    except Exception:
        return ()
    return tuple(tuple(str(c) for c in r) for r in rows)


def _row_health(rows: tuple[tuple[str, ...], ...]) -> float:
    if not rows:
        return 0.0
    flat = sum(rows, ())
    non_empty = sum(1 for c in flat if str(c).strip())
    return non_empty / max(1, len(flat))


def _table_confidence(tables: list) -> float:
    scores = [_row_health(t.rows) for t in tables]
    return sum(scores) / max(1, len(scores))


def _formula_rate(formulas: list) -> float:
    return sum(1 for f in formulas if f.latex) / max(1, len(formulas))
