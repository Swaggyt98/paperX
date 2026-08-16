# Task 1 report: PyMuPDF line-level location contract

## Status

Completed in commit `7ae92f6e6 feat(ai): extract line-level PDF locations`.

## Implementation summary

- Replaced the pypdf visitor / estimated `bbox` path with `PyMuPDFParser`, using structured block/line/span extraction and conversion to standard PDF user-space rectangles.
- Added frozen parser-independent `PdfLocation` and `PdfRect` models; `ParsedParagraph` now exposes `location` and no longer exposes `bbox`.
- Preserved `ParserProvider` as the downstream parser boundary, wired `PyMuPDFParser` into the RabbitMQ parse consumer, and changed callback serialization to the exact `location` payload.
- Removed obsolete bbox tests and pypdf dependency; pinned `PyMuPDF==1.28.0`.

## Files changed

- `main/ai-service/app/parser/models.py`
- `main/ai-service/app/parser/provider.py`
- `main/ai-service/app/core/rabbitmq_consumer.py`
- `main/ai-service/app/core/backend_client.py`
- `main/ai-service/requirements.txt`
- `main/ai-service/tests/test_parser_location.py` (new)
- `main/ai-service/tests/test_fallback_pdf_parser.py`
- `main/ai-service/tests/test_parse_worker.py`
- `main/ai-service/tests/test_backend_client.py`
- `main/ai-service/tests/test_parser_bbox.py` (deleted)

## TDD evidence

Initial model RED command:

```powershell
conda run -n paperx-ai python -m pytest tests/test_parser_location.py -q
```

Result: expected collection failure: `ImportError: cannot import name 'PdfLocation' from app.parser.models`.

Model GREEN command:

```powershell
conda run -n paperx-ai python -m pytest tests/test_parser_location.py -q
```

Result: `1 passed in 0.03s`.

Parser/payload RED command:

```powershell
conda run -n paperx-ai python -m pytest tests/test_parser_location.py tests/test_fallback_pdf_parser.py tests/test_backend_client.py -q
```

Result: expected collection failures because `PyMuPDFParser` did not exist.

## GREEN verification

Focused command:

```powershell
conda run -n paperx-ai python -m pytest tests/test_parser_location.py tests/test_fallback_pdf_parser.py tests/test_parse_worker.py tests/test_backend_client.py -q
```

Result: `13 passed in 0.15s`.

Full AI command:

```powershell
conda run -n paperx-ai python -m pytest -q
```

Result: `326 passed, 1 skipped, 2 warnings in 15.73s`; warnings are pre-existing FastAPI TestClient and pymilvus `pkg_resources` deprecations.

## Self-review

- `git diff --check` passed before staging.
- Confirmed the consumer injects `PyMuPDFParser`, the callback uses only `location`, and `lineRects` is serialized as JSON lists.
- Confirmed all former pypdf visitor, pdftotext fallback, character-width estimation, merged paragraph bbox, and `ParsedPage.runs` code was deleted. The only `bbox` references in active AI code are PyMuPDF's raw structured-extraction input and negative regression assertions.
- Tests cover frozen contract shape, multi-line line rectangles, rotation, landscape dimensions, left-to-right column ordering, and image-only pages without fabricated locations.

## Concerns

None. Image-only pages deliberately produce no text paragraphs, so no synthetic location is emitted.
