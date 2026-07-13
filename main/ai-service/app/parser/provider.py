from typing import Protocol

from app.parser.models import DocumentParseResult, ParsedPage


class ParserProvider(Protocol):
    def parse(self, content: bytes) -> DocumentParseResult:
        """Parse PDF bytes into a normalized document result."""


class FallbackPdfParser:
    def parse(self, content: bytes) -> DocumentParseResult:
        if not content.startswith(b"%PDF"):
            raise ValueError("input is not a PDF")
        return DocumentParseResult(
            page_count=1,
            paragraph_count=0,
            pages=[ParsedPage(page_no=1, text="")],
            parse_quality="LOW",
        )
