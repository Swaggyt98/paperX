from app.parser.models import ParsedParagraph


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