from dataclasses import dataclass


PdfRect = tuple[float, float, float, float]


@dataclass(frozen=True)
class PdfLocation:
    page_no: int
    page_box: PdfRect
    page_width: float
    page_height: float
    source_rotation: int
    line_rects: tuple[PdfRect, ...]


@dataclass(frozen=True)
class ParsedPage:
    page_no: int
    text: str


@dataclass(frozen=True)
class ParsedParagraph:
    page_no: int
    paragraph_index: int
    text: str
    location: PdfLocation | None = None


@dataclass(frozen=True)
class DocumentParseResult:
    page_count: int
    paragraph_count: int
    pages: list[ParsedPage]
    paragraphs: list[ParsedParagraph]
    parse_quality: str
