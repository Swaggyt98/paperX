import json
from pathlib import Path

import pymupdf as fitz
import pytest

from app.parser.models import ParsedParagraph, PdfLocation
from app.parser.provider import PyMuPDFParser


def make_browser_contract_pdf(fixture: dict) -> bytes:
    objects: list[str | None] = [None]

    def set_object(object_id: int, value: str) -> None:
        while len(objects) <= object_id:
            objects.append(None)
        objects[object_id] = value

    glyph_names = {" ": "space", "A": "A", "E": "E", "G": "G", "I": "I", "L": "L", "N": "N", "O": "O", "R": "R", "T": "T", "W": "W"}
    differences = " ".join(f"{ord(character)} /{name}" for character, name in glyph_names.items())
    char_procs = " ".join(f"/{name} 4 0 R" for name in glyph_names.values())
    widths = " ".join("500" for _ in range(58))
    page_ids = [5 + index * 2 for index in range(fixture["pageCount"])]
    set_object(1, "<< /Type /Catalog /Pages 2 0 R >>")
    set_object(2, f"<< /Type /Pages /Count {fixture['pageCount']} /Kids [{' '.join(f'{page_id} 0 R' for page_id in page_ids)}] >>")
    set_object(3, (
        "<< /Type /Font /Subtype /Type3 /Name /F1 /FontBBox [0 -200 500 800] "
        "/FontMatrix [0.001 0 0 0.001 0 0] "
        f"/CharProcs << {char_procs} >> /Encoding << /Type /Encoding /Differences [{differences}] >> "
        f"/FirstChar 32 /LastChar 89 /Widths [{widths}] /Resources << >> >>"
    ))
    set_object(4, "<< /Length 8 >>\nstream\n500 0 d0\nendstream")
    for index, page_id in enumerate(page_ids):
        page_number = index + 1
        content_id = page_id + 1
        if page_number == fixture["targetPage"]:
            x, y = fixture["textOrigin"]
            first, second = fixture["targetLines"]
            content = (
                f"BT /F1 {fixture['fontSize']} Tf {x} {y} Td "
                f"({first}) Tj 0 -{fixture['lineGap']} Td ({second}) Tj ET"
            )
        else:
            content = ""
        set_object(
            page_id,
            f"<< /Type /Page /Parent 2 0 R /MediaBox [{' '.join(map(str, fixture['mediaBox']))}] "
            f"/CropBox [{' '.join(map(str, fixture['pageBox']))}] "
            f"/Resources << /Font << /F1 3 0 R >> >> /Contents {content_id} 0 R >>",
        )
        set_object(content_id, f"<< /Length {len(content.encode('ascii'))} >>\nstream\n{content}\nendstream")
    chunks = [b"%PDF-1.7\n%PaperX\n"]
    offsets = [0]
    size = len(chunks[0])
    for object_id, value in enumerate(objects[1:], start=1):
        offsets.append(size)
        chunk = f"{object_id} 0 obj\n{value}\nendobj\n".encode("ascii")
        chunks.append(chunk)
        size += len(chunk)
    chunks.append(
        (
            f"xref\n0 {len(objects)}\n"
            "0000000000 65535 f \n"
            + "".join(f"{offset:010d} 00000 n \n" for offset in offsets[1:])
            + f"trailer\n<< /Size {len(objects)} /Root 1 0 R >>\nstartxref\n{size}\n%%EOF\n"
        ).encode("ascii")
    )
    return b"".join(chunks)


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
        page_box=(0.0, 0.0, 612.0, 792.0),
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


def test_browser_fixture_location_is_produced_by_pymupdf_parser() -> None:
    fixture = json.loads(
        (Path(__file__).parents[1] / "fixtures" / "pdf-citation-highlight.json").read_text(encoding="utf-8")
    )

    paragraph = next(
        paragraph
        for paragraph in PyMuPDFParser().parse(make_browser_contract_pdf(fixture)).paragraphs
        if paragraph.page_no == fixture["targetPage"]
    )
    expected = fixture["expectedLocation"]

    assert paragraph.text.splitlines() == fixture["targetLines"]
    assert paragraph.location is not None
    assert paragraph.location.page_no == expected["pageNo"]
    assert paragraph.location.page_box == pytest.approx(expected["pageBox"])
    assert paragraph.location.page_width == pytest.approx(expected["pageWidth"])
    assert paragraph.location.page_height == pytest.approx(expected["pageHeight"])
    assert paragraph.location.source_rotation == expected["sourceRotation"]
    for actual_rect, expected_rect in zip(paragraph.location.line_rects, expected["lineRects"], strict=True):
        assert actual_rect == pytest.approx(expected_rect, abs=0.001)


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


def test_parser_uses_absolute_crop_box_coordinates_for_nonzero_origin() -> None:
    with fitz.open() as document:
        page = document.new_page(width=600.0, height=800.0)
        page.set_cropbox(fitz.Rect(50.0, 60.0, 550.0, 740.0))
        page.insert_textbox(fitz.Rect(72.0, 72.0, 300.0, 100.0), "cropped text", fontname="helv", fontsize=12)
        page.set_rotation(270)
        content = document.tobytes()

    location = PyMuPDFParser().parse(content).paragraphs[0].location

    assert location is not None
    assert location.page_box == pytest.approx((50.0, 60.0, 550.0, 740.0))
    assert location.page_width == pytest.approx(500.0)
    assert location.page_height == pytest.approx(680.0)
    assert location.source_rotation == 270
    assert all(
        location.page_box[0] <= x0 < x1 <= location.page_box[2]
        and location.page_box[1] <= y0 < y1 <= location.page_box[3]
        for x0, y0, x1, y1 in location.line_rects
    )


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
