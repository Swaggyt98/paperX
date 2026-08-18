import pymupdf as fitz
import pytest

from app.parser.pdfplumber_parser import PdfplumberParser


def _text_pdf_bytes() -> bytes:
    doc = fitz.open()
    page = doc.new_page()
    page.insert_text((50, 50), "Hello pdfplumber " * 20)
    return doc.tobytes()


def _two_paragraph_pdf_bytes() -> bytes:
    """Two paragraphs separated by vertical gap that pdfplumber's text flow surfaces as a blank line."""
    doc = fitz.open()
    page = doc.new_page(width=612, height=792)
    # Vertical spacing between text boxes ensures pdfplumber emits a blank line in text mode.
    page.insert_textbox(
        fitz.Rect(50, 50, 562, 200),
        "First paragraph here.",
    )
    page.insert_textbox(
        fitz.Rect(50, 350, 562, 500),
        "Second paragraph below.",
    )
    return doc.tobytes()


def test_pdfplumber_parser_returns_paragraphs():
    parser = PdfplumberParser()
    result = parser.parse(_text_pdf_bytes())
    assert result.page_count == 1
    assert result.paragraph_count >= 1
    assert result.parser_used == "PDFPLUMBER"
    assert result.tables == ()
    assert result.formulas == ()
    assert result.figures == ()


def test_pdfplumber_parser_rejects_non_pdf():
    parser = PdfplumberParser()
    with pytest.raises(ValueError, match="not a PDF"):
        parser.parse(b"not a pdf")


def test_pdfplumber_parser_splits_paragraphs_on_double_newline():
    parser = PdfplumberParser()
    result = parser.parse(_two_paragraph_pdf_bytes())
    # at least 2 paragraphs from the double-newline split
    assert result.paragraph_count >= 2
    page_no_to_texts = {}
    for p in result.paragraphs:
        page_no_to_texts.setdefault(p.page_no, []).append(p.text)
    assert any("First paragraph" in t for t in page_no_to_texts.get(1, []))
    assert any("Second paragraph" in t for t in page_no_to_texts.get(1, []))
