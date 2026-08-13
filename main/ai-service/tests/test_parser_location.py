import pymupdf as fitz
import pytest

from app.parser.models import ParsedParagraph, PdfLocation
from app.parser.provider import PyMuPDFParser


def make_pdf(
    blocks: list[tuple[fitz.Rect, str]],
    *,
    width: float = 612.0,
    height: float = 792.0,
    rotation: int = 0,
) -> bytes:
    with fitz.open() as document:
        page = document.new_page(width=width, height=height)
        for rect, text in blocks:
            page.insert_textbox(rect, text, fontname="helv", fontsize=12)
        page.set_rotation(rotation)
        return document.tobytes()


def test_parsed_paragraph_exposes_parser_independent_location() -> None:
    location = PdfLocation(
        page_no=1,
        page_width=612.0,
        page_height=792.0,
        source_rotation=0,
        line_rects=((72.0, 700.0, 240.0, 714.0),),
    )

    paragraph = ParsedParagraph(1, 0, "Traceable line", location)

    assert paragraph.location == location
    assert not hasattr(paragraph, "bbox")


def test_parser_returns_one_rect_per_text_line() -> None:
    content = make_pdf([
        (fitz.Rect(72, 72, 300, 120), "first line\nsecond line"),
    ])

    result = PyMuPDFParser().parse(content)

    location = result.paragraphs[0].location
    assert location is not None
    assert len(location.line_rects) == 2
    assert location.page_width == pytest.approx(612.0)
    assert location.page_height == pytest.approx(792.0)
    assert all(x1 > x0 and y1 > y0 for x0, y0, x1, y1 in location.line_rects)


def test_parser_preserves_source_rotation_and_landscape_geometry() -> None:
    content = make_pdf(
        [(fitz.Rect(72, 72, 300, 100), "landscape text")],
        width=792.0,
        height=612.0,
        rotation=90,
    )

    location = PyMuPDFParser().parse(content).paragraphs[0].location

    assert location is not None
    assert location.source_rotation == 90
    assert location.page_width == pytest.approx(792.0)
    assert location.page_height == pytest.approx(612.0)


def test_parser_orders_left_column_blocks_before_right_column_blocks() -> None:
    content = make_pdf([
        (fitz.Rect(72, 72, 260, 160), "left one\nleft two\nleft three"),
        (fitz.Rect(352, 72, 540, 160), "right one\nright two\nright three"),
    ])

    result = PyMuPDFParser().parse(content)

    assert [paragraph.text for paragraph in result.paragraphs] == [
        "left one\nleft two\nleft three",
        "right one\nright two\nright three",
    ]


def test_parser_does_not_fabricate_location_for_image_only_page() -> None:
    with fitz.open() as document:
        page = document.new_page(width=612.0, height=792.0)
        image = fitz.Pixmap(fitz.csRGB, 1, 1, b"\x00\x00\x00", False)
        page.insert_image(fitz.Rect(72, 72, 144, 144), pixmap=image)
        content = document.tobytes()

    result = PyMuPDFParser().parse(content)

    assert result.pages[0].text == ""
    assert result.paragraphs == []
    assert result.parse_quality == "LOW"
