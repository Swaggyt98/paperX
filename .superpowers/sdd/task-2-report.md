# Task 2 Report — Backend PDF locations

## Scope delivered

- Replaced the development-baseline `bbox_json` columns in V7/V10 with `location_json`.
- Added `PdfLocation` and deterministic `PdfLocationValidator` for page, dimensions,
  rotation, finite line rectangles, and page-bound checks.
- Replaced the active parse callback paragraph `bbox` contract with nullable `location`.
- Validated all callback paragraphs before deleting or writing any paragraph records, then
  persisted only `location_json`.
- Replaced the bbox callback test with location callback/schema coverage and updated the
  four active TDD expectations to `location.lineRects`.

## TDD evidence

### RED

1. `cd main/backend; mvn '-Dtest=PaperParseCallbackLocationTest,PaperParseCallbackApiTest' test`
   initially failed before the test context started because the existing local
   `paperx_test` Flyway history had V7/V10 checksums for the previous bbox baseline.
2. After verifying the target with `show databases like 'paperx_test'`, I recreated only
   that local test database:
   `mysql -h localhost -P 3307 -u paperx -ppaperx -e "drop database paperx_test; create database paperx_test;"`.
3. Re-ran the required RED command:
   `cd main/backend; mvn '-Dtest=PaperParseCallbackLocationTest,PaperParseCallbackApiTest' test`
   → **FAIL**, 20 tests run, 17 errors. The old repository insert targeted the now-absent
   `bbox_json` column (`Unknown column 'bbox_json' in 'field list'`), demonstrating that
   the Java callback/persistence boundary had not yet migrated.

### GREEN

`cd main/backend; mvn '-Dtest=PaperParseCallbackLocationTest,PaperParseCallbackApiTest,PaperInternalApiTest' test`

→ **PASS**, 27 tests run, 0 failures, 0 errors:

- `PaperParseCallbackLocationTest`: 14
- `PaperParseCallbackApiTest`: 6
- `PaperInternalApiTest`: 7

The location test covers submitted JSON-tree persistence, null persistence, all requested
invalid cases (page mismatch, non-positive dimensions, rotation 45, NaN/Infinity, malformed
rectangles, reverse edges, negative coordinates, and page bounds), the stable `400
REQUEST_INVALID` response, no paragraph writes, and both blank-schema column checks.

## Full Backend verification

`cd main/backend; mvn test`

→ **FAIL**, 206 tests run, 26 errors. Every error is an out-of-scope QA/citation fixture or
repository query still using `bbox_json` after V7/V10 correctly removed that column:

- `CitationApiTest`: 3 setup errors
- `QaMessageApiTest`: 23 setup errors

This is the planned Task 3 bbox-to-location citation migration. No bbox compatibility column
or code was retained in Task 2 to mask that dependency.

Known baseline compiler/Mockito warnings were emitted by Maven and did not affect the focused
GREEN run.

## Files changed

- `main/backend/src/main/resources/db/migration/V7__paper_paragraphs.sql`
- `main/backend/src/main/resources/db/migration/V10__qa_schema.sql`
- `main/backend/src/main/java/com/paperx/paper/PdfLocation.java`
- `main/backend/src/main/java/com/paperx/paper/PdfLocationValidator.java`
- `main/backend/src/main/java/com/paperx/paper/PaperParseCallbackRequest.java`
- `main/backend/src/main/java/com/paperx/paper/PaperRepository.java`
- `main/backend/src/test/java/com/paperx/paper/PaperParseCallbackBboxTest.java` (deleted)
- `main/backend/src/test/java/com/paperx/paper/PaperParseCallbackLocationTest.java`
- `docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md`

## Self-review

- `git diff --check` passed.
- Validation is null-safe for nullable `location`, but every non-null field and rectangle is
  checked deterministically before the delete/insert path.
- Invalid callback exceptions remain `IllegalArgumentException("PDF location is invalid.")`,
  using the existing global `400 REQUEST_INVALID` mapping.
- The shared `ObjectMapper` serializes each non-null location once; null uses `Types.OTHER`.
- No active bbox callback/schema contract remains in the paper module; the sole local `bbox`
  mentions are schema assertions proving its absence.

## Concerns / follow-up

- The local `paperx_test` database was intentionally recreated because edited development
  baseline migrations invalidate its old Flyway checksums; it now contains fresh V1–V17
  migrations only.
- Full-suite green is blocked until Task 3 updates the QA/citation persistence and fixtures to
  `location_json`.

## Review follow-up — non-positive paragraph pages

Review found that a `location.pageNo` equal to `paragraphPageNo` could still be `0` or negative.
The root cause was the validator applying equality without a lower bound on `paragraphPageNo`.

### RED

`cd main/backend; mvn '-Dtest=PaperParseCallbackLocationTest' test`

→ **FAIL**, 16 tests run, 2 failures. The new parameterized callback cases with matching
`pageNo=0` and `pageNo=-1` both returned `200` where `400 REQUEST_INVALID` was required.

### Fix and GREEN

The validator now requires `paragraphPageNo >= 1` before retaining its existing equality check
against `location.pageNo`.

`cd main/backend; mvn '-Dtest=PaperParseCallbackLocationTest,PaperParseCallbackApiTest,PaperInternalApiTest' test`

→ **PASS**, 29 tests run, 0 failures, 0 errors:

- `PaperParseCallbackLocationTest`: 16
- `PaperParseCallbackApiTest`: 6
- `PaperInternalApiTest`: 7

## Review follow-up — missing paragraph page

Review found that `PaperRepository` passed `paragraph.pageNo()` to a primitive `int` validator
parameter. A missing `pageNo` with non-null `location` therefore unboxed before validation and
raised an NPE, bypassing the existing invalid-request mapping.

### RED

`cd main/backend; mvn '-Dtest=PaperParseCallbackLocationTest' test`

→ **FAIL**, 17 tests run, 1 error. The new API test posting a valid-looking non-null location
without outer paragraph `pageNo` produced `ServletException` caused by
`NullPointerException: ... PaperParseParagraphRequest.pageNo() is null`, rather than a 400.

### Fix and GREEN

`PdfLocationValidator.validate` now accepts nullable `Integer paragraphPageNo`, explicitly
requires it to be non-null and at least one, and compares it to `location.pageNo` by value.

`cd main/backend; mvn '-Dtest=PaperParseCallbackLocationTest,PaperParseCallbackApiTest,PaperInternalApiTest' test`

→ **PASS**, 30 tests run, 0 failures, 0 errors:

- `PaperParseCallbackLocationTest`: 17
- `PaperParseCallbackApiTest`: 6
- `PaperInternalApiTest`: 7
