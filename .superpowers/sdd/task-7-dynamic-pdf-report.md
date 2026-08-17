# Task 7 — PDF page lifecycle report

Date: 2026-08-13

## Delivered

- Added `PdfPageView`, which maintains a stable page placeholder and only keeps Canvas, PDF.js Text Layer, and citation highlights alive while the page is active.
- Uses one real PDF.js `PageViewport` for Canvas, Text Layer, and `CitationHighlightLayer`; Canvas rendering is DPR-aware.
- Cancels obsolete render and text tasks, clears inactive page pixels/text DOM, calls `PDFPageProxy.cleanup()`, ignores `RenderingCancelledException`, and gives non-cancellation failures a page-local retry control.
- Imported PDF.js viewer CSS once and added the quiet white-paper layering styles, with amber as the only annotation accent.

## TDD evidence

- `PdfPageView.test.tsx` first failed because the component did not exist.
- The lifecycle test now verifies render/text/highlight creation, DPR dimensions, inactive cancellation/resource release, stable placeholder dimensions, page-local retry, and ignored cancellation errors.

## Verification

- `npx vitest run src/tests/PdfPageView.test.tsx src/tests/CitationHighlightLayer.test.tsx` — 7 passed.
- `npx tsc --noEmit` — passed.
- `npx vitest run` — 87 passed.
- `git diff --check` — passed.

## Follow-up

Task 8 should supply combined page rotation and visibility state to this component, use `onFirstHighlight` to complete citation scrolling, and replace the legacy reader paths atomically.

## Review follow-up (2026-08-13)

- Inspected `pdfjs-dist@6.1.200` source: `PDFPageProxy.getViewport` creates `PageViewport`, whose `scale` is the actual viewport scale supplied to the display layer; `pdf_viewer.css` derives `.textLayer` font metrics from `--total-scale-factor`. The page container now receives that CSS custom property from `viewport.scale`, never from the input prop.
- Bound visible render state to the `PDFDocumentProxy` object as well as page, scale, and rotation. A document replacement synchronously hides the old Canvas and Text Layer and unmounts old highlights while the new page promise is pending; async cleanup still cancels/releases the old resources.
- Added regression coverage for the CSS variable and standard selectable `textLayer` contract, text-layer cancellation, and same-page/same-scale document replacement.
- Verification: focused Vitest 8 passed, TypeScript passed, full Vitest 88 passed, and `git diff --check` passed.

## Second review follow-up (2026-08-13)

### PDF.js 6.1.200 source evidence

- `node_modules/pdfjs-dist/build/pdf.mjs` lines 816-821 assign `this.userUnit = userUnit` and `this.scale = scale`, then multiply only the constructor-local value with `scale *= userUnit` for viewport transforms and dimensions. Therefore `viewport.scale` alone excludes `userUnit`.
- `node_modules/pdfjs-dist/web/pdf_viewer.css` lines 6238-6239 define standard page `--user-unit: 1` and `--total-scale-factor: calc(var(--scale-factor) * var(--user-unit))`; the same stylesheet line 649 uses that total factor for `.textLayer` font sizing. `web/pdf_viewer.mjs` lines 6644-6650 sets `--user-unit` on a real page when the runtime viewport differs from 1.
- The component now sets `--total-scale-factor` to `viewport.scale * viewport.userUnit` exactly once. The previous statement that `viewport.scale` already included `userUnit` was incorrect and is superseded by this source-backed conclusion.

### Late TextLayer isolation

- Each document/page/scale/rotation/active/retry render identity has a keyed TextLayer DOM container. The active `TextLayer` captures its own container in the effect, so cancellation cleanup and a late chunk only affect that owned (possibly detached) container, never the replacement layer.
- New red/green coverage uses a non-default runtime-shaped `userUnit: 2` viewport (asserts effective factor `2.5`) and deliberately appends stale text after cancellation and a document switch (asserts it cannot enter the visible replacement layer).
- Verification: focused Vitest 10 passed, TypeScript passed, full Vitest 90 passed, and `git diff --check` passed.
