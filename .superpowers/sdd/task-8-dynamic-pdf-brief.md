### Task 8: Continuous viewer、toolbar、visibility and citation navigation

**Files:**
- Create: `main/frontend/src/components/paper/pdf/PdfToolbar.tsx`
- Create: `main/frontend/src/components/paper/PdfDocumentViewer.tsx`
- Modify: `main/frontend/src/components/paper/PaperReaderLayout.tsx`
- Modify: `main/frontend/src/app/papers/[id]/page.tsx`
- Modify: `main/frontend/src/components/citation/CitationCard.tsx`
- Modify: `main/frontend/src/app/globals.css`
- Create: `main/frontend/src/tests/PdfDocumentViewer.test.tsx`
- Modify: `main/frontend/src/tests/qa-components.test.tsx`
- Modify: `main/frontend/src/tests/frontend-redesign.test.tsx`
- Delete: `main/frontend/src/components/paper/HighlightedPdfPage.tsx`
- Delete: `main/frontend/src/components/paper/PdfPreviewPanel.tsx`
- Delete: `main/frontend/src/components/citation/CitationMapPanel.tsx`
- Delete: `main/frontend/src/tests/HighlightedPdfPage.test.tsx`
- Delete: `main/frontend/src/tests/CitationMapPanel.test.tsx`

**Interfaces:**
- Consumes: Task 6 source/location and Task 7 `PdfPageView`。
- Produces: one continuous viewer for both ordinary reading and citation highlights; URL restoration remains `/papers/{paperId}?page=&paragraphId=&citationId=`。

- [ ] **Step 1: Write failing viewer state and visibility tests**

Mock `IntersectionObserver`, `ResizeObserver`, `loadPdfJs()` and a three-page document. Assert initial state creates three stable placeholders but only page 1 and adjacent page 2 are active. Trigger page 2 visibility and assert active pages become 1/2/3. Trigger page 1/2 exit and assert page 1 releases rendering while placeholder height remains unchanged.

Assert current page is the intersecting page with the largest `intersectionRatio`.

- [ ] **Step 2: Write failing interaction and citation-jump tests**

Assert toolbar operations:

```ts
await user.click(screen.getByRole("button", { name: "放大" }));
expect(page2).toHaveAttribute("data-scale", "1.25");
await user.click(screen.getByRole("button", { name: "顺时针旋转" }));
expect(page2).toHaveAttribute("data-rotation", "90");
```

Use scale steps `0.5, 0.75, 1, 1.25, 1.5, 2`, clamp at both ends, and make “适合宽度” recompute on `ResizeObserver`. With a target on page 3, assert page 3 becomes active before `scrollIntoView({block:"center"})` is called on the first highlight. With null location, assert target page scrolling and visible text `该引用暂无精确位置`.

- [ ] **Step 3: Run viewer tests and verify the old conditional reader fails**

Run:

```powershell
npx vitest run src/tests/PdfDocumentViewer.test.tsx src/tests/qa-components.test.tsx src/tests/frontend-redesign.test.tsx
```

Expected: FAIL because ordinary reading and citation mode still use separate iframe/PNG components.

- [ ] **Step 4: Implement the minimal toolbar**

Props:

```ts
type PdfToolbarProps = {
  currentPage: number;
  pageCount: number;
  scale: number;
  onScaleChange(scale: number): void;
  onFitWidth(): void;
  onRotate(delta: -90 | 90): void;
};
```

Buttons have Chinese accessible names, disabled states at scale limits, and page text `第 N 页 / M 页`. Do not add thumbnails, search, bookmarks or persistence.

- [ ] **Step 5: Implement document loading and stable page metadata**

On `paperId` change:

```ts
const pdfjs = await loadPdfJs();
const loadingTask = pdfjs.getDocument(apiClient.getPaperPdfSource(paperId));
const document = await loadingTask.promise;
const pages = await Promise.all(
  Array.from({ length: document.numPages }, async (_, index) => {
    const page = await document.getPage(index + 1);
    const viewport = page.getViewport({ scale: 1, rotation: page.rotate });
    return {
      pageNumber: index + 1,
      intrinsicRotation: page.rotate,
      width: viewport.width,
      height: viewport.height,
    };
  }),
);
```

Destroy `loadingTask/document` on unmount. Show document-level retry for password, corrupt file, 401/403 or transport failure; never create an iframe fallback.

- [ ] **Step 6: Implement continuous visibility, fit-width and combined rotation**

Maintain `Set<number> visiblePages`; derive active pages by adding `page-1/page/page+1`. Recompute the scale-1 viewport for `(intrinsicRotation + userRotation + 360) % 360`, then calculate fit width as `(containerWidth - horizontalPadding) / rotatedViewport.width`. Pass that same combined rotation to `PdfPageView`; do not modify stored rectangles.

Debounce resize/fit-width updates with one animation frame and cancel it during cleanup. Page containers remain mounted for the document lifetime.

- [ ] **Step 7: Integrate citation state and remove coordinate text**

`PaperDetailPage` computes:

```ts
const citationLocation = citationDetail && samePaper(citationDetail.paperId, paperId)
  ? citationDetail.location
  : null;
```

Pass `paperId`, filename, `targetPageNo`, and `citationLocation` to a single `PdfDocumentViewer`. `PaperReaderLayout` no longer branches between two readers. `CitationCard` keeps the link but replaces raw coordinates with `已获取原文定位` or `该引用暂无精确位置`.

- [ ] **Step 8: Delete the old components/tests and remove old CSS/API references**

Run:

```powershell
rg -n "HighlightedPdfPage|PdfPreviewPanel|CitationMapPanel|getPaperPageRender|getPaperFileBlob|citationBbox|bbox_json|CitationDetail.*bbox|612|792|iframe" main/frontend/src/app main/frontend/src/components main/frontend/src/lib main/frontend/src/types
```

Expected after cleanup: no old component/API/bbox/fixed-size/iframe matches. Numeric `612/792` may remain only inside deliberate test fixtures that verify non-fixed page sizes; rename fixture constants if needed so the production search is empty.

- [ ] **Step 9: Run Frontend unit tests, typecheck and production build**

Run:

```powershell
npx vitest run
npx tsc --noEmit
npm run build
```

Expected: all commands PASS; specifically the previous `Object.defineProperty called on non-object` error must not occur.

- [ ] **Step 10: Commit**

```powershell
git add -- main/frontend/src/components/paper/pdf/PdfToolbar.tsx main/frontend/src/components/paper/PdfDocumentViewer.tsx main/frontend/src/components/paper/PaperReaderLayout.tsx main/frontend/src/components/citation/CitationCard.tsx main/frontend/src/app/globals.css main/frontend/src/tests/PdfDocumentViewer.test.tsx main/frontend/src/tests/qa-components.test.tsx main/frontend/src/tests/frontend-redesign.test.tsx
git add -- ':(literal)main/frontend/src/app/papers/[id]/page.tsx'
git add -u -- main/frontend/src/components/paper/HighlightedPdfPage.tsx main/frontend/src/components/paper/PdfPreviewPanel.tsx main/frontend/src/components/citation/CitationMapPanel.tsx main/frontend/src/tests/HighlightedPdfPage.test.tsx main/frontend/src/tests/CitationMapPanel.test.tsx
git commit -m "feat(frontend): add continuous dynamic PDF highlights"
```

---

