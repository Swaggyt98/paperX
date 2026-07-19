from app.parser.provider import FallbackPdfParser


def make_text_pdf(text: str) -> bytes:
    stream = f"BT\n/F1 24 Tf\n100 700 Td\n({text}) Tj\nET".encode("ascii")
    objects = [
        b"<< /Type /Catalog /Pages 2 0 R >>",
        b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        (
            b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] "
            b"/Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>"
        ),
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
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
    output.extend(
        (
            f"trailer\n<< /Size {len(objects) + 1} /Root 1 0 R >>\n"
            f"startxref\n{xref_offset}\n%%EOF\n"
        ).encode("ascii")
    )
    return bytes(output)


def test_fallback_pdf_parser_extracts_page_text_and_paragraph_count() -> None:
    result = FallbackPdfParser().parse(make_text_pdf("Edge perception sample paragraph."))

    assert result.page_count == 1
    assert result.paragraph_count == 1
    assert result.pages[0].page_no == 1
    assert result.pages[0].text == "Edge perception sample paragraph."
    assert result.paragraphs[0].page_no == 1
    assert result.paragraphs[0].paragraph_index == 0
    assert result.paragraphs[0].text == "Edge perception sample paragraph."
    assert result.parse_quality == "OK"
