from app.parser.models import DocumentParseResult
from app.parser.provider import ParserProvider


class _StubParser:
    def parse(self, content: bytes) -> DocumentParseResult:
        return DocumentParseResult(
            page_count=0,
            paragraph_count=0,
            pages=[],
            paragraphs=[],
            parse_quality="OK",
        )


def test_parser_provider_is_protocol():
    stub = _StubParser()
    assert isinstance(stub, ParserProvider)


def test_dummy_bytes_returns_zero_pages():
    stub = _StubParser()
    result = stub.parse(b"%PDF-1.4 dummy")
    assert result.page_count == 0
