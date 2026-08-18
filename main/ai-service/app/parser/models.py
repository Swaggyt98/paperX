from dataclasses import dataclass
from typing import Literal


PdfRect = tuple[float, float, float, float]

BlockType = Literal["TEXT", "TABLE", "FIGURE", "FORMULA"]
ParserUsed = Literal["DOCLING", "PYMUPDF", "PDFPLUMBER", "SCANNED"]
ParseQuality = Literal["OK", "WARN", "LOW"]
FormulaDisplayMode = Literal["display", "inline"]


@dataclass(frozen=True)
class PdfLocation:
    page_no: int
    page_box: PdfRect
    page_width: float
    page_height: float
    source_rotation: int
    line_rects: tuple[PdfRect, ...]


@dataclass(frozen=True)
class ParsedPage:
    page_no: int
    text: str


@dataclass(frozen=True)
class ParsedParagraph:
    page_no: int
    paragraph_index: int
    text: str
    location: PdfLocation | None = None
    block_type: BlockType = "TEXT"


@dataclass(frozen=True)
class ParsedFigure:
    figure_no: int            # 1-based, scoped to paper
    caption: str
    page_no: int
    bbox: PdfRect             # [x0, y0, x1, y1] PDF user-space, bottom-left origin


@dataclass(frozen=True)
class ParsedTable:
    table_no: int
    caption: str
    page_no: int
    bbox: PdfRect
    rows: tuple[tuple[str, ...], ...]   # structured rows; header lives at rows[0]


@dataclass(frozen=True)
class ParsedFormula:
    formula_no: int
    page_no: int
    bbox: PdfRect
    latex: str | None         # display = required, inline = optional
    display_mode: FormulaDisplayMode


@dataclass(frozen=True)
class DocumentParseResult:
    page_count: int
    paragraph_count: int
    pages: list[ParsedPage]
    paragraphs: list[ParsedParagraph]
    parse_quality: ParseQuality

    # ====== spec 7.1 additions ======
    tables: tuple[ParsedTable, ...] = ()
    formulas: tuple[ParsedFormula, ...] = ()
    figures: tuple[ParsedFigure, ...] = ()
    parser_used: ParserUsed = "DOCLING"
    parser_quality_warnings: tuple[str, ...] = ()
    tables_confidence: float | None = None         # 0.0 ~ 1.0; fallback path may be None
    formula_extraction_rate: float | None = None   # ratio of formulas with non-None latex
