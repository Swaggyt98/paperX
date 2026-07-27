from io import BytesIO
import shutil
import subprocess
import tempfile
from pathlib import Path
from typing import Protocol

from app.parser.models import DocumentParseResult, ParsedPage, ParsedParagraph


class ParserProvider(Protocol):
    def parse(self, content: bytes) -> DocumentParseResult:
        """Parse PDF bytes into a normalized document result."""


# Text width is approximated as len(text) * font_size * 0.5 because pypdf
# does not expose per-character widths without pdfminer/pymupdf.
_TEXT_WIDTH_FACTOR = 0.5


def _estimate_bbox(text, x, y, font_size):
    width = max(1.0, len(text) * font_size * _TEXT_WIDTH_FACTOR)
    return [x, y - font_size, x + width, y]


def _normalize_text(text):
    return "\n".join(line.rstrip() for line in text.strip().splitlines())


def _parse_with_pypdf(content):
    try:
        from pypdf import PdfReader
    except ModuleNotFoundError:
        return None

    reader = PdfReader(BytesIO(content))
    pages = []
    for index, page in enumerate(reader.pages):
        text_chunks = []
        runs = []

        def _visitor(text, _cm, tm, _fontdict, fontsize, _chunks=text_chunks, _runs=runs):
            x = float(tm[4])
            y = float(tm[5])
            _chunks.append(text)
            stripped = text.strip()
            if stripped:
                _runs.append((stripped, x, y, float(fontsize)))
            return text

        page.extract_text(visitor_text=_visitor)
        full_text = "".join(text_chunks)
        pages.append(
            ParsedPage(
                page_no=index + 1,
                text=_normalize_text(full_text),
                runs=tuple(runs),
            )
        )
    return pages


def _parse_with_pdftotext(content):
    if shutil.which("pdftotext") is None:
        raise RuntimeError("no PDF fallback parser is available")

    with tempfile.TemporaryDirectory() as temp_dir:
        pdf_path = Path(temp_dir) / "input.pdf"
        text_path = Path(temp_dir) / "output.txt"
        pdf_path.write_bytes(content)
        subprocess.run(
            ["pdftotext", "-layout", str(pdf_path), str(text_path)],
            check=True,
            capture_output=True,
        )
        raw_pages = text_path.read_text(encoding="utf-8", errors="replace").split("\f")

    pages = [
        ParsedPage(
            page_no=index + 1,
            text=_normalize_text(text),
            runs=(),
        )
        for index, text in enumerate(raw_pages)
        if text.strip()
    ]
    return pages or [ParsedPage(page_no=1, text="", runs=())]


class FallbackPdfParser:
    def parse(self, content):
        if not content.startswith(b"%PDF"):
            raise ValueError("input is not a PDF")
        pages = _parse_with_pypdf(content)
        if pages is None:
            pages = _parse_with_pdftotext(content)

        paragraphs = _extract_paragraphs(pages)
        return DocumentParseResult(
            page_count=len(pages),
            paragraph_count=len(paragraphs),
            pages=pages,
            paragraphs=paragraphs,
            parse_quality="OK" if paragraphs else "LOW",
        )


def _split_paragraphs(text):
    return [block.strip() for block in text.split("\n\n") if block.strip()]


def _extract_paragraphs(pages):
    paragraphs = []
    for page in pages:
        runs = list(page.runs)
        cursor = 0
        for index, block in enumerate(_split_paragraphs(page.text)):
            consumed_text = []
            consumed_runs = []
            while cursor < len(runs):
                run_text, run_x, run_y, run_fs = runs[cursor]
                consumed_text.append(run_text)
                consumed_runs.append(runs[cursor])
                cursor += 1
                joined = "".join(consumed_text).strip()
                if joined == block.strip():
                    break
                if joined.startswith(block.strip()) and len(joined) >= len(block.strip()):
                    break
            bbox = _merge_run_bboxes(consumed_runs) if consumed_runs else None
            paragraphs.append(
                ParsedParagraph(
                    page_no=page.page_no,
                    paragraph_index=index,
                    text=block,
                    bbox=bbox,
                )
            )
    return paragraphs


def _merge_run_bboxes(runs):
    if not runs:
        return None
    x0 = min(run[1] for run in runs)
    y0 = min(run[2] - run[3] for run in runs)
    x1 = max(
        run[1] + len(run[0]) * run[3] * _TEXT_WIDTH_FACTOR for run in runs
    )
    y1 = max(run[2] for run in runs)
    if x1 <= x0 or y1 <= y0:
        return None
    return [x0, y0, x1, y1]