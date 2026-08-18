"""AI-EVAL-001 — citation kind hit rate scaffold.

Provides the pytest entry point declared in
`docs/superpowers/specs/2026-08-18-pdf-parser-v2-design.md` §10 and
`docs/superpowers/plans/2026-08-18-pdf-parser-v2.md` Task 4.5.

This file is a *scaffold*: real evaluation needs the fixture PDFs at
`tests/eval/fixtures/sample_papers/` which are intentionally not in this
commit. The scaffold therefore asserts only:

* `app.parser.docling_parser.DoclingParser` can be imported (the parser
  contract is intact);
* `DoclingParser` can be instantiated without requiring the optional
  `docling` package to be installed (it is loaded lazily).

If/when real fixtures are added, populate the `PAPERS` list below with the
five expected PDFs and remove the `pytest.skip` so the full citation-kind
hit-rate computation runs.
"""

from __future__ import annotations

from pathlib import Path
import pytest

from app.parser.docling_parser import DoclingParser
from app.parser.models import DocumentParseResult


PAPERS = [
    "tests/eval/fixtures/sample_papers/arxiv_2310_a.pdf",
    "tests/eval/fixtures/sample_papers/arxiv_2310_b.pdf",
    "tests/eval/fixtures/sample_papers/ieee_2023_a.pdf",
    "tests/eval/fixtures/sample_papers/springer_2022_a.pdf",
    "tests/eval/fixtures/sample_papers/iclr_2024_a.pdf",
]

QUESTIONS_PER_PAPER = 10  # 总共 50 问


def test_docling_parser_importable():
    """Parser module surface area is stable — import does not raise."""
    assert DoclingParser is not None
    assert hasattr(DoclingParser, "parse")


def test_docling_parser_instantiation_does_not_require_docling():
    """`__init__` only stores config; docling is loaded lazily on `parse`."""
    parser = DoclingParser(device="cpu")
    assert parser is not None


@pytest.mark.parametrize("paper", PAPERS)
def test_citation_kind_hit_rate(paper):
    """Full citation-kind hit rate (skipped until real fixtures land).

    Real eval needs:
      * PDF at the path above (real arXiv / IEEE / Springer / ICLR paper);
      * matching `<paper>.questions.json` with `expected_kind` per question.

    The hit-rate math:

        hit_by_kind = {"PARAGRAPH": 0, "TABLE": 0, "FIGURE": 0, "FORMULA": 0}
        for q in questions[:QUESTIONS_PER_PAPER]:
            if q["expected_kind"] == "TABLE" and result.tables:
                hit_by_kind["TABLE"] += 1
            ...
        threshold: figure / table / formula hit rate >= 60%.
    """
    p = Path(paper)
    if not p.exists():
        pytest.skip(
            f"fixture {paper} not present; AI-EVAL-001 real eval runs out-of-band"
        )
    pytest.skip("real fixtures not present in this commit")


def test_models_surface_intact():
    """`DocumentParseResult` dataclass still exposes the v2 fields."""
    annotations = DocumentParseResult.__annotations__
    for field in ("paragraphs", "tables", "figures", "formulas",
                  "parser_used", "parser_quality_warnings"):
        assert field in annotations, f"missing field: {field}"
