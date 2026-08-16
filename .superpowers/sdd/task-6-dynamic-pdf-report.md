# Task 6 — PDF.js primitives report

Date: 2026-08-13

## Delivered

- Locked `pdfjs-dist` to `6.1.200` and added a browser-only, cached PDF.js loader with a local worker URL.
- Added `PdfLocation`, an authenticated PDF.js document source, and a viewport-based multi-line citation highlight layer.
- Added regression coverage for authenticated source construction, reversed viewport rectangles, page filtering, and first-rectangle handoff.

## TDD evidence

- API contract test first failed because `getPaperPdfSource` was absent.
- Highlight-layer test first failed because the component was absent.

## Verification

- `npx vitest run src/tests/api.test.ts src/tests/CitationHighlightLayer.test.tsx` — 17 passed.
- `npx tsc --noEmit` — passed.
- `npx vitest run` — 83 passed.
- `git diff --check` — passed.

## Sequencing deviation

The task brief says to remove the old Blob/PNG APIs and `CitationDetail.bbox`. Existing reader components and baseline tests still use them, while their replacements and deletion are assigned to Task 8. Per controller direction, Task 6 retains those legacy members temporarily alongside the new API so TypeScript and the complete baseline remain green. Task 8 must remove them atomically; this is not a compatibility design decision.

## Follow-up concern

The original task brief called for `convertToViewportRectangle`, which is not exposed by `pdfjs-dist@6.1.200`. The layer now uses the supported `convertToViewportPoint` for both corners and normalizes their coordinates with `Math.min`/`Math.abs`; this preserves the no-manual-Y-flip requirement and lets Task 7 pass the real `PageViewport` directly.

## Review follow-up (2026-08-13)

- Added the `pdf-citation-highlight` class while keeping geometry inline; Task 7 owns the visual CSS.
- Updated the root `SETUP.md` in the same dependency change: Node.js is now documented as Node 22.13+ (Node 22 LTS), `pdfjs-dist@6.1.200` is installed exactly with a local Worker and authenticated Range source, and the obsolete iframe/PDFBox guidance is removed.
- Verification: focused Vitest 17 passed, TypeScript passed, full Vitest 83 passed, and `git diff --check` passed.
