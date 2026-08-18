from unittest.mock import MagicMock, patch
import pytest

from app.parser.docling_parser import DoclingParser


def _make_mock_page(page_no=1):
    page = MagicMock()
    page.page_no = page_no
    page.size = MagicMock(width=612.0, height=792.0)
    page.texts = [
        MagicMock(text=f"Paragraph {page_no}.{i}", bbox=None) for i in range(2)
    ]
    page.figures = []
    page.tables = []
    page.formulas = []
    return page


def _make_mock_document(pages=1):
    doc = MagicMock()
    doc.pages = [_make_mock_page(i + 1) for i in range(pages)]
    return doc


def _make_mock_converter(document):
    converter = MagicMock()
    converter.convert.return_value.document = document
    return converter


@patch("app.parser.docling_parser._import_docling")
def test_docling_parser_returns_paragraphs(mock_import):
    mock_import.return_value = _make_mock_converter(_make_mock_document(1))
    parser = DoclingParser()
    result = parser.parse(b"%PDF-1.4 dummy")
    assert result.page_count == 1
    assert result.paragraph_count == 2
    assert result.parser_used == "DOCLING"


@patch("app.parser.docling_parser._import_docling")
def test_docling_parser_maps_blocks_paragraphs_as_text(mock_import):
    mock_import.return_value = _make_mock_converter(_make_mock_document(2))
    parser = DoclingParser()
    result = parser.parse(b"%PDF-1.4 dummy")
    assert result.page_count == 2
    assert all(p.block_type == "TEXT" for p in result.paragraphs)
    assert len(result.figures) == 0
    assert len(result.tables) == 0
    assert len(result.formulas) == 0


@patch("app.parser.docling_parser._import_docling")
def test_docling_parser_raises_docling_unavailable_when_missing(mock_import):
    mock_import.side_effect = ImportError("docling is not installed")
    parser = DoclingParser()
    with pytest.raises(RuntimeError, match="docling_unavailable"):
        parser.parse(b"%PDF-1.4 dummy")


@patch("app.parser.docling_parser._import_docling")
def test_docling_parser_rejects_non_pdf(mock_import):
    # Should not even touch converter
    parser = DoclingParser()
    with pytest.raises(ValueError, match="not a PDF"):
        parser.parse(b"not a pdf")
    assert not mock_import.called


@patch("app.parser.docling_parser._import_docling")
def test_docling_parser_lazy_converter_loaded_only_once(mock_import):
    converter = _make_mock_converter(_make_mock_document(1))
    mock_import.return_value = converter
    parser = DoclingParser()
    parser.parse(b"%PDF-1.4 x")
    parser.parse(b"%PDF-1.4 y")
    assert mock_import.call_count == 1
