# Final Fix Report

## Root Causes

- Authentication was checked only by API-backed pages, leaving static `AppShell` routes reachable without a local token. API 401 responses also left the stale token in storage and were rendered as ordinary page errors.
- Knowledge-base creation and paper upload treated a failed follow-up refresh as a failed mutation. That left completed mutations in a retry state and could reject from the form submit path.
- The upload panel cleared React state but not the browser-owned file input value.
- PDF validation accepted either a PDF MIME type or a `.pdf` suffix, so contradictory metadata was accepted.
- Polling had sequential scheduling, but its E2E did not prove the terminal state, non-overlap, or stop condition.

## Changed Files

- `main/frontend/src/components/app/AppShell.tsx`
- `main/frontend/src/lib/auth.ts`
- `main/frontend/src/lib/api.ts`
- `main/frontend/src/app/knowledge-bases/page.tsx`
- `main/frontend/src/app/knowledge-bases/[id]/page.tsx`
- `main/frontend/src/components/paper/PaperUploadPanel.tsx`
- `main/frontend/src/components/paper/PaperList.tsx`
- `main/frontend/src/lib/upload-validation.ts`
- `main/frontend/src/tests/api.test.ts`
- `main/frontend/src/tests/upload-validation.test.ts`
- `main/frontend/src/tests/e2e/auth.spec.ts`
- `main/frontend/src/tests/e2e/knowledge-bases.spec.ts`
- `main/frontend/src/tests/e2e/knowledge-base-workbench.spec.ts`

## TDD Evidence

- Red: `npm test -- --run src/tests/upload-validation.test.ts src/tests/api.test.ts` exited `1`: both conflict cases were accepted, including `payload.exe` with `application/pdf`.
- Red: focused `auth.spec.ts` reported the missing-token and API-401 regressions as failed before the implementation; its process later timed out during Windows teardown.
- Green: focused unit/API suite passed after the implementation.

## Tests Run

| Command | Result | Exit code |
| --- | --- | --- |
| `cmd /d /c "npm test -- --run src/tests/upload-validation.test.ts src/tests/api.test.ts"` | Expected red: 2 failures proving conflicting PDF metadata was accepted. | 1 |
| `cmd /d /c "npm test -- --run src/tests/upload-validation.test.ts src/tests/api.test.ts src/tests/auth.test.ts"` | 3 files, 8 tests passed. | 0 |
| `cmd /d /c "npm run build"` | Next.js production build passed. | 0 |
| `cmd /d /c "npm run test:e2e"` | All 13 assertions reported `ok`, including auth redirects, refresh-failure behavior, file reset, and terminal polling. The command timed out during Windows teardown. | 124 |
| `cmd /d /c "npm test -- --run"` | 3 files, 8 tests passed. | 0 |

## Remaining Concerns

- `PLAYWRIGHT_CHROMIUM_EXECUTABLE` was not present in the environment. The default Chromium run executed all 13 assertions successfully, then exceeded the 180-second command timeout during Windows teardown. No process-killing workaround was added.
- The requested dialog accessibility refactor was intentionally left out because it is outside this small review-fix wave.

## Final Re-review Fix Follow-up

### Root Cause Notes

- `PAPER-E2E-001` delayed a GET for only 300ms, which could not expose overlap across the 5-second interval. The production poller already schedules the next refresh after the previous one settles; the regression now delays the third GET for 6 seconds and observes the terminal state.
- `KnowledgeBaseCreateDialog` allowed a rejected parent `onCreate` promise to escape the async submit handler. The parent already renders the backend error code, so the dialog now catches that rejection and preserves the retryable form.
- `requestJson` captured the request token for its authorization header but cleared storage for every 401 response. A delayed old-token response could therefore remove a newer login token; cleanup and the unauthorized event now require the current token to equal the request token.

### Tests Run

| Command | Result | Exit code |
| --- | --- | --- |
| `cmd /d /c "npm test -- --run src/tests/api.test.ts"` before implementation | Expected red: 1 of 4 tests failed because the delayed old-token 401 removed `new-token`. | 1 |
| `cmd /d /c "npm run test:e2e -- knowledge-bases.spec.ts"` before implementation | Expected red: the create-failure test reported a `pageerror`; 3 other tests were `ok` before Windows teardown timed out. | 124 |
| `cmd /d /c "npm test -- --run src/tests/api.test.ts"` | 4 tests passed. | 0 |
| `cmd /d /c "npm run test:e2e -- knowledge-bases.spec.ts knowledge-base-workbench.spec.ts"` | All 10 focused E2E assertions reported `ok`, including the 6-second delayed polling request and create-failure `pageerror` check; teardown timed out after 141.252s. | 124 |
| `cmd /d /c "npm test -- --run"` | 3 files, 9 tests passed. | 0 |
| `cmd /d /c "npm run build"` | Next.js production build passed. | 0 |
| `cmd /d /c "npm run test:e2e"` | All 13 E2E assertions reported `ok`; Windows teardown timed out after 191.239s. | 124 |

### Commit

- `fix: close frontend async race cases`

### Remaining Concerns

- Playwright completed every focused and full-suite assertion, but the Windows teardown did not exit before the command time limit. No process-killing workaround was added.
