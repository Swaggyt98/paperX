### Task 1: PyMuPDF 行级位置契约

**Files:**
- Modify: `main/ai-service/app/parser/models.py`
- Modify: `main/ai-service/app/parser/provider.py`
- Modify: `main/ai-service/app/core/rabbitmq_consumer.py`
- Modify: `main/ai-service/app/core/backend_client.py`
- Modify: `main/ai-service/requirements.txt`
- Delete: `main/ai-service/tests/test_parser_bbox.py`
- Create: `main/ai-service/tests/test_parser_location.py`
- Modify: `main/ai-service/tests/test_fallback_pdf_parser.py`
- Modify: `main/ai-service/tests/test_parse_worker.py`
- Modify: `main/ai-service/tests/test_backend_client.py`

**Interfaces:**
- Produces: `PdfLocation(page_no, page_width, page_height, source_rotation, line_rects)` and `PyMuPDFParser.parse(content) -> DocumentParseResult`。
- Consumes: raw PDF `bytes`; no Backend or MinerU types。

- [ ] **Step 1: Pin PyMuPDF and write the failing model/contract tests**

In `requirements.txt`, replace `pypdf` with:

```text
PyMuPDF==1.28.0
```

Create tests that construct the normalized contract and assert immutability-friendly tuple geometry:

```python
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
```

- [ ] **Step 2: Run the model test and verify the old contract fails**

Run:

```powershell
conda activate paperx-ai
cd main/ai-service
python -m pytest tests/test_parser_location.py -q
```

Expected: FAIL because `PdfLocation` and `ParsedParagraph.location` do not exist.

- [ ] **Step 3: Implement the normalized dataclasses**

Use this public shape in `models.py`:

```python
PdfRect = tuple[float, float, float, float]

@dataclass(frozen=True)
class PdfLocation:
    page_no: int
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
```

- [ ] **Step 4: Write parser tests for multiple lines, page geometry, rotation, two columns and image-only pages**

Build deterministic PDFs with PyMuPDF in the test itself. Assert exact invariants, not font-dependent pixel equality:

```python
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
```

Add separate assertions for `source_rotation == 90`, landscape width/height, left-column block ordering before right-column block, and `location is None` for an image-only page.

- [ ] **Step 5: Run parser tests and verify failure comes from the old pypdf implementation**

Run `python -m pytest tests/test_parser_location.py tests/test_fallback_pdf_parser.py -q`.

Expected: FAIL because `PyMuPDFParser` is absent and the current parser emits one estimated rectangle.

- [ ] **Step 6: Implement `PyMuPDFParser` with standard PDF coordinate conversion**

Keep `ParserProvider` unchanged and replace the estimation path with structured extraction:

```python
class PyMuPDFParser:
    def parse(self, content: bytes) -> DocumentParseResult:
        if not content.startswith(b"%PDF"):
            raise ValueError("input is not a PDF")
        document = fitz.open(stream=content, filetype="pdf")
        pages: list[ParsedPage] = []
        paragraphs: list[ParsedParagraph] = []
        for page_index, page in enumerate(document):
            page_no = page_index + 1
            blocks = page.get_text("dict", sort=True).get("blocks", [])
            page_text: list[str] = []
            paragraph_index = 0
            for block in blocks:
                if block.get("type") != 0:
                    continue
                lines = [line for line in block.get("lines", []) if _line_text(line)]
                text = "\n".join(_line_text(line) for line in lines).strip()
                if not text:
                    continue
                rects = tuple(_to_pdf_rect(page, line["bbox"]) for line in lines)
                location = PdfLocation(
                    page_no=page_no,
                    page_width=float(page.cropbox.width),
                    page_height=float(page.cropbox.height),
                    source_rotation=int(page.rotation),
                    line_rects=rects,
                )
                paragraphs.append(ParsedParagraph(page_no, paragraph_index, text, location))
                page_text.append(text)
                paragraph_index += 1
            pages.append(ParsedPage(page_no, "\n\n".join(page_text)))
        return DocumentParseResult(
            page_count=len(pages),
            paragraph_count=len(paragraphs),
            pages=pages,
            paragraphs=paragraphs,
            parse_quality="OK" if paragraphs else "LOW",
        )

def _line_text(line: dict) -> str:
    return "".join(str(span.get("text", "")) for span in line.get("spans", [])).strip()

def _to_pdf_rect(page: fitz.Page, bbox: tuple[float, float, float, float]) -> PdfRect:
    rect = fitz.Rect(bbox) * ~page.transformation_matrix
    return (float(rect.x0), float(rect.y0), float(rect.x1), float(rect.y1))
```

Import with `import pymupdf as fitz`. Open the document with `with fitz.open(stream=content, filetype="pdf") as document:` so success and failure paths both close native resources. Do not retain `_TEXT_WIDTH_FACTOR`, `_estimate_bbox`, `_merge_run_bboxes`, pypdf visitor runs or `pdftotext` coordinate guesses.

- [ ] **Step 7: Switch the worker and callback payload to the new contract**

Inject `PyMuPDFParser()` in `RabbitMqParseConsumer`. Serialize location exactly as:

```python
def _location_payload(location: PdfLocation | None) -> dict[str, object] | None:
    if location is None:
        return None
    return {
        "pageNo": location.page_no,
        "pageWidth": location.page_width,
        "pageHeight": location.page_height,
        "sourceRotation": location.source_rotation,
        "lineRects": [list(rect) for rect in location.line_rects],
    }
```

The paragraph payload key must be `"location"`; assert `"bbox" not in paragraph_payload` in `test_backend_client.py`.

- [ ] **Step 8: Run AI专项 and commit**

Run:

```powershell
python -m pytest tests/test_parser_location.py tests/test_fallback_pdf_parser.py tests/test_parse_worker.py tests/test_backend_client.py -q
```

Expected: all selected tests PASS.

Commit:

```powershell
git add main/ai-service
git commit -m "feat(ai): extract line-level PDF locations"
```

---

