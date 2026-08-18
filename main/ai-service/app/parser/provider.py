from typing import Protocol, runtime_checkable

import pymupdf as fitz

from app.parser.models import (
    DocumentParseResult,
    ParsedPage,
    ParsedParagraph,
    PdfLocation,
    PdfRect,
)


@runtime_checkable
class ParserProvider(Protocol):
    def parse(self, content: bytes) -> DocumentParseResult:
        """Parse PDF bytes into a normalized document result."""


class PyMuPDFParser:
    def parse(self, content: bytes) -> DocumentParseResult:
        if not content.startswith(b"%PDF"):
            raise ValueError("input is not a PDF")

        with fitz.open(stream=content, filetype="pdf") as document:
            pages: list[ParsedPage] = []
            paragraphs: list[ParsedParagraph] = []
            for page_index, page in enumerate(document):
                page_no = page_index + 1
                blocks = page.get_text("dict", sort=True).get("blocks", [])
                page_text: list[str] = []
                paragraph_index = 0
                for block in blocks:
                    if block.get("type") != 0:
                        continue
                    lines = [line for line in block.get("lines", []) if _line_text(line)]
                    text = "\n".join(_line_text(line) for line in lines).strip()
                    if not text:
                        continue
                    location = PdfLocation(
                        page_no=page_no,
                        page_box=_page_box(page),
                        page_width=float(page.cropbox.width),
                        page_height=float(page.cropbox.height),
                        source_rotation=int(page.rotation),
                        line_rects=tuple(_to_pdf_rect(page, line["bbox"]) for line in lines),
                    )
                    paragraphs.append(ParsedParagraph(page_no, paragraph_index, text, location))
                    page_text.append(text)
                    paragraph_index += 1
                pages.append(ParsedPage(page_no, "\n\n".join(page_text)))

        return DocumentParseResult(
            page_count=len(pages),
            paragraph_count=len(paragraphs),
            pages=pages,
            paragraphs=paragraphs,
            parse_quality="OK" if paragraphs else "LOW",
        )


def _line_text(line: dict) -> str:
    return "".join(str(span.get("text", "")) for span in line.get("spans", [])).strip()


def _to_pdf_rect(page: fitz.Page, bbox: tuple[float, float, float, float]) -> PdfRect:
    page_x0, _, _, page_y1 = _page_box(page)
    rect = fitz.Rect(bbox)
    return (
        float(page_x0 + rect.x0),
        float(page_y1 - rect.y1),
        float(page_x0 + rect.x1),
        float(page_y1 - rect.y0),
    )


def _page_box(page: fitz.Page) -> PdfRect:
    crop_box = page.cropbox
    media_box = page.mediabox
    return (
        float(crop_box.x0),
        float(media_box.y1 - crop_box.y1),
        float(crop_box.x1),
        float(media_box.y1 - crop_box.y0),
    )
