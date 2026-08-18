"""PdfplumberParser — fallback 3 解析器。

Pdfplumber 不提供 tables / formulas / figures artifacts，仅用作文本级 fallback。
"""
import io
import re

import pdfplumber

from app.parser.models import (
    DocumentParseResult,
    ParsedPage,
    ParsedParagraph,
)
from app.parser.provider import ParserProvider

# pdfplumber 0.11 的 extract_text() 会把段落分隔折叠成单个 ``\n``，丢失段落信号；
# 因此主路径改用 extract_text_lines() 按垂直间距分组。仅在无法获得行信息（如扫描件）
# 时回退到基于 ``\n\n`` 的正则拆分。
_PARAGRAPH_BREAK = re.compile(r"(?:\r?\n[ \t]*){2,}")
_LINE_GAP_MULTIPLIER = 1.5


class PdfplumberParser:
    def parse(self, content: bytes) -> DocumentParseResult:
        if not content.startswith(b"%PDF"):
            raise ValueError("input is not a PDF")
        pages: list[ParsedPage] = []
        paragraphs: list[ParsedParagraph] = []
        with pdfplumber.open(io.BytesIO(content)) as pdf:
            for page_index, page in enumerate(pdf.pages, start=1):
                text = page.extract_text() or ""
                pages.append(ParsedPage(page_no=page_index, text=text))
                for p_idx, para_text in enumerate(_split_paragraphs(page)):
                    if not para_text:
                        continue
                    paragraphs.append(
                        ParsedParagraph(
                            page_no=page_index,
                            paragraph_index=p_idx,
                            text=para_text,
                        )
                    )
        return DocumentParseResult(
            page_count=len(pages),
            paragraph_count=len(paragraphs),
            pages=pages,
            paragraphs=paragraphs,
            parse_quality="OK" if paragraphs else "LOW",
            parser_used="PDFPLUMBER",
        )


def _split_paragraphs(page) -> list[str]:
    """Group pdfplumber text lines into paragraphs based on vertical gap.

    pdfplumber 0.11's ``extract_text()`` collapses paragraph breaks to a single
    ``\\n`` (lossy), so a regex over the joined text cannot recover paragraph
    boundaries. ``extract_text_lines()`` exposes per-line ``top`` / ``bottom``
    coordinates; consecutive lines whose vertical gap exceeds ~1.5x the
    average line height belong to different paragraphs.
    """
    lines = page.extract_text_lines() or []
    if not lines:
        text = page.extract_text() or ""
        return [p.strip() for p in _PARAGRAPH_BREAK.split(text) if p.strip()]

    heights = [max(ln["bottom"] - ln["top"], 1.0) for ln in lines]
    avg_height = sum(heights) / len(heights)
    threshold = avg_height * _LINE_GAP_MULTIPLIER

    groups: list[list[str]] = [[lines[0]["text"]]]
    for prev, cur in zip(lines, lines[1:]):
        gap = cur["top"] - prev["bottom"]
        if gap > threshold:
            groups.append([cur["text"]])
        else:
            groups[-1].append(cur["text"])

    return [
        " ".join(group).strip()
        for group in groups
        if " ".join(group).strip()
    ]
