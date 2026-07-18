# Task 4 Report: Knowledge Base Paper Workbench

## Status

Completed. Implemented the knowledge-base detail route at `/knowledge-bases/[id]` with paper listing, PDF upload, parse status display, processing polling, and a disabled QA entry point.

## Scope

- Added `PaperStatusBadge`, `PaperList`, and `PaperUploadPanel`.
- Added the disabled `AskEntryPanel`; it does not imply QA support is available.
- Added the client-side workbench route and connected it only to `apiClient.listPapers` and `apiClient.uploadPaper`.
- Reused `validatePdfFile` from Task 1 without changing its implementation or tests.
- Added `knowledge-base-workbench.spec.ts` for `FE-E2E-003` and `PAPER-E2E-001`.

## TDD Evidence

1. Added the workbench E2E tests before the workbench route and components existed.
2. Ran `npm run test:e2e -- knowledge-base-workbench.spec.ts`; both tests failed before implementation because the workbench route was absent.
3. After implementation, the initial E2E run identified two ambiguous text locators in the test. The assertions were tightened to target the upload heading and exact status text; no production behavior change was needed.
4. Reran focused E2E: both `FE-E2E-003` and `PAPER-E2E-001` assertions passed.

## Verification

| Command | Result |
| --- | --- |
| `npm test -- --run src/tests/upload-validation.test.ts` | All 3 assertions passed, then Vitest stayed in watch mode and the shell command timed out. |
| `npm exec vitest -- run src/tests/upload-validation.test.ts` | Passed: 1 file, 3 tests. |
| `npm run test:e2e -- knowledge-base-workbench.spec.ts` | Both focused assertions passed: `FE-E2E-003` and `PAPER-E2E-001`. The shell command timed out during Windows teardown after the assertions completed. |
| `npm run build` | Passed; Next.js compiled successfully and emitted `/knowledge-bases/[id]`. |

## Commit

- `feat: add knowledge base paper workbench`

## Concerns

- Playwright's focused test command reports both tests as `ok`, then exceeds the command timeout during Windows teardown. This matches the known environment limitation around process cleanup; no broad process-killing workaround was added.
- The requested `npm test -- --run ...` form unexpectedly launches Vitest watch mode in this environment. The equivalent non-watch Vitest command was run and passed.

## Fix Follow-up

### Root Cause Evidence

- `handleUpload` caught an `ApiClientError` and returned normally, so `PaperUploadPanel` treated the resolved callback as a successful upload and cleared its selected file and copyright confirmation. The new `PAPER-E2E-005` reproduced this before the fix: the backend error code rendered, but the checkbox was unchecked after the failed POST.
- Processing polling used `setInterval`, which can issue a new `listPapers` call before the previous request resolves. Refreshes now use sequential `setTimeout` scheduling, and a monotonic refresh id prevents an older response or error from replacing newer state.
- A successful active refresh now clears the displayed stale load/poll error code.

### Tests Run

| Command | Result | Exit code |
| --- | --- | --- |
| `npm run test:e2e -- knowledge-base-workbench.spec.ts` before production fix | First four assertions passed; `PAPER-E2E-005` failed as expected because the copyright checkbox was cleared after an API failure. The process later timed out during Windows teardown. | 124 |
| `npm exec vitest -- run src/tests/upload-validation.test.ts` | Passed: 1 file, 3 tests. | 0 |
| `npm run test:e2e -- knowledge-base-workbench.spec.ts` after fix | All 5 assertions passed, including non-PDF blocking, copyright blocking, and failed-upload retry state/error code. The process timed out during Windows teardown after assertions completed. | 124 |
| `npm run build` | Passed; Next.js compiled and emitted `/knowledge-bases/[id]`. | 0 |

### Concerns

- The focused Playwright command still exits 124 only because the Windows teardown exceeds the command timeout after all five assertions report `ok`; no process-killing workaround was added.
