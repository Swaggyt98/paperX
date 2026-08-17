# Task 8 — Continuous PDF viewer report

Date: 2026-08-13
Base: `91183c88c`

## Delivered

- Added a single PDF.js continuous reader for ordinary reading and citation navigation.
- Added stable all-page placeholders, IntersectionObserver visibility, adjacent-page activation, and largest-intersection current-page tracking.
- Added the restrained Chinese PDF toolbar with fixed manual zoom steps, fit-width ResizeObserver/RAF updates, and 90-degree rotation.
- Combined each page's intrinsic rotation with user rotation exactly once and used the rotated scale-1 viewport for fit width and placeholder dimensions.
- Activated citation target pages before first-highlight scrolling; null locations scroll to the page and show `该引用暂无精确位置`.
- Added document-level and page-level retry paths with no secondary renderer.
- Replaced raw citation coordinates with availability text and prevented stale locations while switching citation IDs.
- Removed the old PNG/iframe readers, citation map, blob/page-render API helpers, old tests/CSS, `CitationDetail.bbox`, fixed Letter dimensions, and react-pdf references.

## TDD and review

- RED verified the missing viewer, visibility, toolbar, citation jump, and location display behavior before implementation.
- Added an offscreen-target regression test after self-review found that IntersectionObserver could deactivate a target before its highlight was ready.
- Independent review found one Important stale-citation race; reproduced with a page-level failing test, then fixed by clearing citation detail at request start.
- Independent review had no Critical or Minor findings after that finding was addressed.

## Final verification

- `npx vitest run`: 21 files, 96 tests passed.
- `npx tsc --noEmit`: passed.
- `npm run build`: passed; Next.js production build generated all routes.
- `git diff --check`: passed.
- Whole-frontend residual gate for old components, API helpers, bbox, fixed `612/792`, iframe, and react-pdf references: `NO_RESIDUAL_MATCHES`.

## Concerns

- No known Task 8 blockers. Browser visual/E2E validation remains appropriate at the later integrated acceptance task with live services and a real PDF.

## Mandatory review follow-up

- Bound loaded citation details to the citation ID that produced them, so an immediate render after a URL citation switch cannot publish the previous highlight.
- Standardized fit-width measurements on usable content width: ResizeObserver content-box widths are used directly, while the initial `clientWidth` fallback removes padding once.
- Added RAF-throttled scroll geometry measurement so the toolbar's current page follows the highest visible slot even when IntersectionObserver thresholds do not emit.
- Cancelled pending fit-width RAF work when manual zoom leaves fit mode and whenever the document resets.
- Tracked and cancelled pending page-only citation jumps when the target changes, clears, or the viewer unmounts.
- Added focused regressions for all five review findings; the post-fix focused run passed 15/15 tests.

### Follow-up verification

- `npx vitest run src/tests/PdfDocumentViewer.test.tsx src/tests/paper-detail-citation.test.tsx`: 2 files, 15 tests passed.
- `npx vitest run`: 21 files, 102 tests passed.
- `npx tsc --noEmit`: passed.
- `npm run build`: passed; Next.js production build generated all routes.
- `git diff --check`: passed.
- Whole-frontend source residual gate: `NO_RESIDUAL_MATCHES`.

## Second mandatory review follow-up

- Changed scroll fallback ranking to the actual clipped two-dimensional intersection area divided by page-slot area, with non-positive slot dimensions ignored.
- Added a mixed-width, horizontally clipped rotated-page regression where vertical-only ranking selects the wrong page.
- Bound queued fit-width and page-jump RAF callbacks to a paper/target identity updated synchronously during render, so callbacks from previous props no-op before passive cleanup.
- Used a layout-effect test harness to invoke stale callbacks after the replacement render but before passive effects, proving the ordering rather than relying on RTL's eventual effect flush.

### Second follow-up verification

- `npx vitest run src/tests/PdfDocumentViewer.test.tsx src/tests/paper-detail-citation.test.tsx`: 2 files, 18 tests passed.
- `npx vitest run`: 21 files, 105 tests passed.
- `npx tsc --noEmit`: passed.
- `npm run build`: passed; Next.js production build generated all routes.
- `git diff --check`: passed.
- Whole-frontend source residual gate: `NO_RESIDUAL_MATCHES`.
