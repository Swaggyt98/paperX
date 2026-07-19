from dataclasses import dataclass


@dataclass(frozen=True)
class ParsedPage:
    page_no: int
    text: str


@dataclass(frozen=True)
class ParsedParagraph:
    page_no: int
    paragraph_index: int
    text: str


@dataclass(frozen=True)
class DocumentParseResult:
    page_count: int
    paragraph_count: int
    pages: list[ParsedPage]
    paragraphs: list[ParsedParagraph]
    parse_quality: str
