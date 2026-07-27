from io import BytesIO

from pypdf import PdfReader

from app.parser.models import ParsedParagraph
from app.parser.provider import FallbackPdfParser


def _make_pdf(runs):
    parts = [b"BT\n"]
    for text, x, y, font_size in runs:
        parts.append(f"/F1 {font_size} Tf\n".encode("ascii"))
        parts.append(f"{x} {y} Td\n".encode("ascii"))
        parts.append(f"({text}) Tj\n".encode("ascii"))
    parts.append(b"ET")
    stream = b"".join(parts)
    objects = [
        b"<< /Type /Catalog /Pages 2 0 R >>",
        b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        (b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] "
         b"/Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>"),
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>",
        b"<< /Length " + str(len(stream)).encode("ascii") + b" >>\nstream\n" + stream + b"\nendstream",
    ]
    output = bytearray(b"%PDF-1.4\n")
    offsets = [0]
    for index, obj in enumerate(objects, 1):
        offsets.append(len(output))
        output.extend(f"{index} 0 obj\n".encode("ascii"))
        output.extend(obj)
        output.extend(b"\nendobj\n")
    xref_offset = len(output)
    output.extend(f"xref\n0 {len(objects) + 1}\n".encode("ascii"))
    output.extend(b"0000000000 65535 f \n")
    for offset in offsets[1:]:
        output.extend(f"{offset:010d} 00000 n \n".encode("ascii"))
    output.extend((f"trailer\n<< /Size {len(objects) + 1} /Root 1 0 R >>\nstartxref\n{xref_offset}\n%%EOF\n").encode("ascii"))
    return bytes(output)


def test_parsed_paragraph_has_bbox_field() -> None:
    p = ParsedParagraph(
        page_no=1,
        paragraph_index=0,
        text="hello world",
        bbox=[0.0, 0.0, 100.0, 12.0],
    )
    assert p.bbox == [0.0, 0.0, 100.0, 12.0]


def test_parsed_paragraph_bbox_defaults_to_none() -> None:
    p = ParsedParagraph(page_no=1, paragraph_index=0, text="hi")
    assert p.bbox is None


def test_pypdf_path_extracts_bbox_with_position() -> None:
    pdf_bytes = _make_pdf([
        ("Hello world", 100, 700, 12),
        ("Second paragraph here", 100, 650, 14),
    ])
    result = FallbackPdfParser().parse(pdf_bytes)
    assert result.page_count == 1

    paragraphs = [p for p in result.paragraphs if p.text.strip()]
    assert paragraphs, "expected at least one non-empty paragraph"

    for paragraph in paragraphs:
        assert paragraph.bbox is not None, f"bbox is None: {paragraph.text!r}"
        assert len(paragraph.bbox) == 4
        x0, y0, x1, y1 = paragraph.bbox
        assert x0 <= x1, f"x0 > x1 in {paragraph.text!r}"
        assert y0 <= y1, f"y0 > y1 in {paragraph.text!r}"