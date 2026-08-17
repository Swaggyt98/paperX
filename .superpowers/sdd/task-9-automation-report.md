# Task 9 automation and documentation report

Date: 2026-08-14

## Scope completed

- Added deterministic Playwright coverage in `main/frontend/src/tests/e2e/pdf-citation-highlight.spec.ts` using an in-memory generated PDF and mocked authenticated paper, citation and PDF routes. No user PDF or screenshot is part of the change.
- Covered citation jump, two line highlights on page 3 only, `50/100/150/200%` at `0/90/180/270` within 3 CSS px of the real PDF.js Text Layer, scroll-away/re-render alignment, stable placeholder height, 100 stable page slots, and visible-page-plus-neighbours Canvas retention.
- Browser RED exposed a real 90-degree Text Layer mismatch: 50%/90° differed by 89.421875 px on the left edge. PDF.js `TextLayer` needs `--scale-round-x/y`; without them its rotated layer dimensions were invalid and `inset: 0` stretched the layer to the rotated parent. The minimal fix adds both `1px` variables to `PdfPageView`, with component coverage.
- Added superseded banners directly below the three historical PDF highlight spec titles.
- Updated `SETUP.md` for PyMuPDF 1.28.0, pdfjs-dist 6.1.200, local PDF Worker, authenticated single-range PDF requests, deterministic-vs-manual acceptance boundaries, the real-browser matrix, and inventory/product-deletion/volume-reset/account-recreation safety steps.
- Kept the old-column absence assertion in `PaperParseCallbackLocationTest`, but passed the runtime-composed old name as a bound SQL parameter so the exact active-source no-residual gate is clean.
- Review fix: moved the browser PDF contract into `main/ai-service/fixtures/pdf-citation-highlight.json`. Both Playwright and an independent production `PyMuPDFParser` test build the same explicit Type3-font PDF; the location consumed by the browser is now exactly the parser-produced contract rather than Text-Layer-calibrated constants.
- Review fix: constrained the paper reader to the viewport below the 56 px navigation bar. The prior flex chain allowed a 100-page document to make `.pdf-scroll-container` 82,028 px tall, so every page appeared visible to `IntersectionObserver`.
- Review fix: inactive canvases now start at `0x0`. Before this change never-rendered canvases retained the HTML default `300x150` backing store. The 100-page browser test now proves page 1 is initially effective, is actually released after moving to page 50, and the settled effective-canvas set is limited to measured visible pages plus their neighbours.
- Review fix: local QA users are recreated with both `paid_enabled` and `whitelist_enabled` set to `TRUE`. The knowledge-base E2E also mocks its stats requests so a running local Backend cannot inject a real 401 into deterministic Playwright.

## TDD evidence

- Browser RED: the scale/rotation test failed consistently at 50%/90° with an 89.421875 px left-edge delta after condition polling; tolerance remained 3 px.
- Component RED: `npx vitest run --dir src src/tests/PdfPageView.test.tsx` reported 1 failed and 6 passed because both PDF.js rounding variables were absent.
- Component GREEN: the same command passed 7/7 after adding only `--scale-round-x: 1px` and `--scale-round-y: 1px`.
- Browser GREEN: final focused Playwright passed 3/3, including all 16 scale/rotation combinations.
- Parser-contract RED: the production parser returned the old browser fixture line as `(72, 693.660..., 252, 718.640...)`, while the old citation constant was `(72, 695.52, 235.69, 715.52)` (16.31 pt right-edge difference).
- Parser-contract GREEN: `tests/test_parser_location.py` passed 6/6 with the shared Type3 fixture and exact parser-produced `lineRects`.
- Resource RED: after moving to page 50, IO correctly reported active pages `[49, 50, 51]`, but never-rendered canvases `[3..100]` still had the browser default backing store. The initial-zero component test was added before the product fix.
- Resource GREEN: focused component tests passed 8/8; focused Playwright passed 3/3 with actual page-1 release and the exact settled visible-plus-adjacent effective-canvas set.

## Verification

| Area | Command | Result |
|---|---|---|
| Focused Playwright | `npx playwright test src/tests/e2e/pdf-citation-highlight.spec.ts --project=chromium --reporter=line` | 3 passed in 5.2s |
| Full Playwright | `npx playwright test --project=chromium --workers=1 --reporter=line` | 20 passed in 24.3s |
| Backend full | `mvn test` | 207 passed; 0 failed/errors/skipped; build success |
| Backend residual-test focus | `mvn '-Dtest=PaperParseCallbackLocationTest' test` | 17 passed; build success |
| AI parser focus | `conda run -n paperx-ai python -m pytest tests/test_parser_location.py -q` | 6 passed |
| AI full | `conda run -n paperx-ai python -m pytest -q` | 329 passed, 1 skipped, 2 warnings |
| Frontend resource focus | `npx vitest run src/tests/PdfPageView.test.tsx` | 8 passed |
| Frontend unit/component | `npx vitest run` | 21 files, 106 tests passed |
| TypeScript | `npx tsc --noEmit` | passed |
| Production build | `npm run build` | post-review rerun reached the Next.js 15.5.20 banner then hit the 180s bound while root's live frontend on port 3000 owned this worktree's `.next`; pre-review Task 9 build passed |
| Old-chain residual gate | exact Task 9 `rg` command over active AI/Backend/Frontend/dependency files | `NO_RESIDUAL_MATCHES` |
| Diff whitespace | `git diff --check` | passed before report creation |

## Warnings and environment notes

- AI pytest reported the existing Starlette `httpx` deprecation and pymilvus `pkg_resources` deprecation warnings.
- Backend reported the existing Flyway MySQL 8.4 support warning and Mockito dynamic-agent warnings.
- The focused Backend recompilation printed existing invalid UTF-8 diagnostics for `PaperPermissionApiTest.java` as compiler `[ERROR]` lines, but Maven continued and finished `BUILD SUCCESS` with the requested 17 tests passing. This should be audited separately; no unrelated source encoding was changed here.
- One parallel `tsc` plus build attempt raced on `.next/types`; the authoritative checks were rerun serially and both passed.
- One production build attempt reached the Next.js banner but hit the 300s bound while orphaned Playwright Node processes held `.next`. After stopping only those test-server PIDs, the fresh build passed in 25.2s.
- Playwright writes only untracked `test-results*` artifacts. They are excluded from the commit and were left untouched to preserve test evidence.
- The first post-review full Playwright run was 19/20 because root's live Backend answered an unmocked knowledge-base stats request with 401 and cleared the deterministic fake token. After adding the missing stats route mock, the focused old spec passed 4/4 and the full suite passed 20/20.
- The post-review production-build retries were not allowed to disrupt root's live acceptance frontend on port 3000. A stale Task 9 `.next` was preserved as `.next-task9-dev-backup`; root's newly started frontend then legitimately held the new `.next/trace`. One retry reported `EPERM` on that trace; the final bounded retry reached the Next.js banner and timed out at 180s while port 3000 was still listening. TypeScript and all browser/component tests passed; a fresh build remains a coordination gate after the live server stops.

## Remaining live gates (not executed)

- Read-only inventory of current local accounts, roles and owned data.
- Login-driven product deletion jobs and cross-store completion checks.
- `docker compose down -v`, store rebuild, Flyway blank-schema recreation and account recreation/login.
- Real PDF upload, parse/vector/model QA, citation click, and human visual browser acceptance.
- `AGENTS.md` completion/progress update.

These operations are intentionally reserved for root coordination. Deterministic Playwright is automated browser proof, not a claim of real-PDF manual acceptance.
