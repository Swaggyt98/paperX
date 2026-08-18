import pytest

from app.parser.mineru_parser_stub import MinerUParser


def test_mineruparser_stub_raises_not_implemented():
    parser = MinerUParser()
    with pytest.raises(NotImplementedError, match="future top-tier"):
        parser.parse(b"%PDF-1.4")


def test_mineruparser_stub_rejects_non_pdf():
    # mineru stub is a future top-tier entry; non-PDF guard can either raise NotImplementedError
    # or ValueError; we assert it raises SOME pre-parse refusal.
    parser = MinerUParser()
    with pytest.raises((NotImplementedError, ValueError)):
        parser.parse(b"not a pdf")
