# Task 4: Authenticated single-range PDF streaming report

Date: 2026-08-13

## Scope

Implemented authenticated full and single-range PDF streaming for `GET /api/v1/papers/{paperId}/file`.

- Added `HttpByteRange` and `PaperRangeNotSatisfiableException`.
- Added `PaperObjectStorage.openRange(objectKey, offset, length)` and MinIO offset/length reads.
- Kept the existing ownership check before Range parsing and object-storage access.
- Full requests return `200` with `Accept-Ranges: bytes`; valid single ranges return `206`; invalid or multiple ranges return empty `416` responses with `Content-Range: bytes */<size>`.

## TDD evidence

### RED

1. Added `HttpByteRangeTest`, then ran `mvn '-Dtest=HttpByteRangeTest' test`.
   - Expected compilation failure occurred because `HttpByteRange` and `PaperRangeNotSatisfiableException` did not exist.
2. Added MVC expectations for full, three valid single-range forms, invalid/multiple `416`, and forbidden storage isolation, then ran `mvn '-Dtest=PaperApiTest' test`.
   - Expected compilation failure occurred because `PaperObjectStorage.openRange` did not exist.

### GREEN

1. Implemented the parser and exception; `mvn '-Dtest=HttpByteRangeTest' test` passed: 2 tests, 0 failures.
2. Implemented the storage contract, MinIO range read, authorized service flow, controller response headers/status, and `416` handler.
3. Fixed the range test fixture to create a fresh `ByteArrayInputStream` for each repeated mock call.
4. Ran `mvn '-Dtest=HttpByteRangeTest,PaperApiTest' test` successfully: 16 tests, 0 failures.

## Full verification

Ran from `main/backend`:

```powershell
mvn test
```

Result: **215 tests, 0 failures, 0 errors, 0 skipped**.

## Self-review

- Reuse: no existing PaperX range parser or storage-range helper; the existing storage abstraction is the correct extension point. Spring `HttpRange` does not match the required `HttpByteRange.parse` / reject-multiple-ranges contract.
- Efficiency: MinIO uses native `offset` and `length`; no full object buffering is introduced.
- Security: owner verification precedes Range parsing and all object-storage opens; 403 test verifies no storage interaction.
- Scope: no PDFBox/page-render code was changed.

## Non-blocking environment output

Maven reports pre-existing Flyway MySQL 8.4 support and Mockito dynamic-agent warnings. The command still completed successfully with the pass count above.
