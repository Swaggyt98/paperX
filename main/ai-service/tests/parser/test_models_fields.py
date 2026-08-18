from app.parser.models import (
    DocumentParseResult,
    ParsedFigure,
    ParsedFormula,
    ParsedPage,
    ParsedParagraph,
    ParsedTable,
    PdfRect,
)


def test_document_parse_result_accepts_artifacts() -> None:
    # Default-empty artifact tuples + parser_used default per spec 7.1.
    result = DocumentParseResult(
        page_count=0,
        paragraph_count=0,
        pages=[],
        paragraphs=[],
        parse_quality="OK",
    )
    assert result.tables == ()
    assert result.formulas == ()
    assert result.figures == ()
    assert result.parser_used == "DOCLING"
    assert result.parser_quality_warnings == ()
    assert result.tables_confidence is None
    assert result.formula_extraction_rate is None


def test_parsed_paragraph_defaults_to_text_block() -> None:
    paragraph = ParsedParagraph(
        page_no=1, paragraph_index=0, text="x", location=None
    )
    assert paragraph.block_type == "TEXT"


def test_parsed_figure_required_fields() -> None:
    bbox: PdfRect = (0.0, 0.0, 100.0, 100.0)
    figure = ParsedFigure(
        figure_no=1, caption="Figure 1", page_no=2, bbox=bbox
    )
    rebuilt = ParsedFigure(**{
        "figure_no": figure.figure_no,
        "caption": figure.caption,
        "page_no": figure.page_no,
        "bbox": figure.bbox,
    })
    assert rebuilt == figure
    assert rebuilt.figure_no == 1
    assert rebuilt.caption == "Figure 1"
    assert rebuilt.page_no == 2
    assert rebuilt.bbox == bbox


def test_parsed_table_rows_tuple() -> None:
    rows: tuple[tuple[str, ...], ...] = (
        ("col_a", "col_b"),
        ("1", "2"),
        ("3", "4"),
    )
    table = ParsedTable(
        table_no=7,
        caption="Table 7",
        page_no=3,
        bbox=(10.0, 20.0, 110.0, 120.0),
        rows=rows,
    )
    assert table.rows == rows
    assert isinstance(table.rows, tuple)
    assert isinstance(table.rows[0], tuple)
    rebuilt = ParsedTable(**{
        "table_no": table.table_no,
        "caption": table.caption,
        "page_no": table.page_no,
        "bbox": table.bbox,
        "rows": table.rows,
    })
    assert rebuilt == table


def test_parsed_formula_inline() -> None:
    bbox: PdfRect = (5.0, 5.0, 50.0, 25.0)
    formula = ParsedFormula(
        formula_no=2,
        page_no=4,
        bbox=bbox,
        latex=None,
        display_mode="inline",
    )
    assert formula.latex is None
    assert formula.display_mode == "inline"
    rebuilt = ParsedFormula(**{
        "formula_no": formula.formula_no,
        "page_no": formula.page_no,
        "bbox": formula.bbox,
        "latex": formula.latex,
        "display_mode": formula.display_mode,
    })
    assert rebuilt == formula


def test_parsed_page_unchanged() -> None:
    # Sanity: existing ParsedPage contract preserved for downstream code.
    page = ParsedPage(page_no=1, text="hello")
    assert page.page_no == 1
    assert page.text == "hello"
