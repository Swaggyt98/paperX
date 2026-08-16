### Task 7: Canvas/Text/Highlight page lifecycle

**Files:**
- Create: `main/frontend/src/components/paper/pdf/PdfPageView.tsx`
- Create: `main/frontend/src/tests/PdfPageView.test.tsx`
- Modify: `main/frontend/src/app/globals.css`

**Interfaces:**
- Consumes: `PDFDocumentProxy`, active flag, scale, combined rotation and nullable citation location。
- Produces: a stable-size page container that renders Canvas/Text/Highlight only while active and cancels obsolete tasks。

- [ ] **Step 1: Write failing lifecycle tests with a fake PDF page**

The fake must expose `getViewport`, `render`, `streamTextContent` and `cleanup`. Assert:

```ts
expect(page.render).toHaveBeenCalledTimes(1);
expect(textLayer.render).toHaveBeenCalledTimes(1);
expect(screen.getAllByTestId("pdf-citation-highlight")).toHaveLength(2);
```

Rerender with `active={false}` and assert `renderTask.cancel()`, empty Canvas dimensions, removed Text Layer children, preserved wrapper `style.width/style.height`, and `page.cleanup()`.

- [ ] **Step 2: Run the test and verify component absence**

Run `npx vitest run src/tests/PdfPageView.test.tsx`.

Expected: FAIL because `PdfPageView` does not exist.

- [ ] **Step 3: Implement one shared viewport and cancellable rendering**

Use:

```ts
const viewport = page.getViewport({ scale, rotation });
canvas.style.width = `${viewport.width}px`;
canvas.style.height = `${viewport.height}px`;
canvas.width = Math.floor(viewport.width * devicePixelRatio);
canvas.height = Math.floor(viewport.height * devicePixelRatio);
const renderTask = page.render({
  canvasContext: context,
  viewport,
  transform: devicePixelRatio === 1 ? undefined : [devicePixelRatio, 0, 0, devicePixelRatio, 0, 0],
});
const textLayer = new pdfjs.TextLayer({
  textContentSource: page.streamTextContent(),
  container: textLayerElement,
  viewport,
});
```

Cancellation exceptions named `RenderingCancelledException` are ignored; other failures set the page-only error state with a retry button. A generation counter prevents late promises from attaching stale layers.

- [ ] **Step 4: Add layer CSS with browser-like selection behavior**

Use a relative white page container, Canvas at layer 0, highlight at layer 1, Text Layer at layer 2. Text must remain selectable; highlight uses translucent amber without borders:

```css
.pdf-citation-highlight {
  position: absolute;
  background: rgb(250 204 21 / 32%);
  border-radius: 2px;
  pointer-events: none;
}
.pdf-text-layer { position: absolute; inset: 0; overflow: hidden; line-height: 1; }
.pdf-text-layer span { position: absolute; transform-origin: 0 0; color: transparent; cursor: text; }
```

Import `pdfjs-dist/web/pdf_viewer.css` once from `globals.css` and use PDF.js's standard `textLayer` class on the container; do not duplicate its transform rules manually.

- [ ] **Step 5: Run page tests, typecheck and commit**

Run:

```powershell
npx vitest run src/tests/PdfPageView.test.tsx src/tests/CitationHighlightLayer.test.tsx
npx tsc --noEmit
```

Expected: PASS.

Commit:

```powershell
git add main/frontend/src/components/paper/pdf main/frontend/src/tests/PdfPageView.test.tsx main/frontend/src/app/globals.css
git commit -m "feat(frontend): render selectable PDF page layers"
```

---

