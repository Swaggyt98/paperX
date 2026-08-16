### Task 6: PDF.js source、types and line-highlight geometry

**Files:**
- Modify: `main/frontend/package.json`
- Modify: `main/frontend/package-lock.json`
- Create: `main/frontend/src/lib/pdfjs.ts`
- Modify: `main/frontend/src/lib/api.ts`
- Modify: `main/frontend/src/types/index.ts`
- Create: `main/frontend/src/components/paper/pdf/CitationHighlightLayer.tsx`
- Create: `main/frontend/src/tests/CitationHighlightLayer.test.tsx`
- Modify: `main/frontend/src/tests/api.test.ts`

**Interfaces:**
- Consumes: Task 3 `CitationDetail.location`; Task 4 `/papers/{id}/file`。
- Produces: `loadPdfJs()`, `apiClient.getPaperPdfSource(paperId)` and viewport-based `CitationHighlightLayer`。

- [ ] **Step 1: Install the locked package and write failing type/API tests**

Run:

```powershell
cd main/frontend
npm install pdfjs-dist@6.1.200 --save-exact
```

Define the expected type in tests:

```ts
const location: PdfLocation = {
  pageNo: 3,
  pageWidth: 612,
  pageHeight: 792,
  sourceRotation: 0,
  lineRects: [[72, 700, 300, 714], [72, 682, 250, 696]],
};
```

Mock `getAccessToken()` and assert `getPaperPdfSource(4001)` returns:

```ts
{
  url: "/api/v1/papers/4001/file",
  httpHeaders: { Authorization: "Bearer access-token" },
  withCredentials: false,
}
```

- [ ] **Step 2: Run API tests and verify the old blob API fails the contract**

Run `npx vitest run src/tests/api.test.ts`.

Expected: FAIL because `getPaperPdfSource` and `PdfLocation` are missing.

- [ ] **Step 3: Implement client-only PDF.js loading and local worker setup**

Use a single cached promise:

```ts
export type PdfJsModule = typeof import("pdfjs-dist");

let modulePromise: Promise<PdfJsModule> | null = null;

export function loadPdfJs(): Promise<PdfJsModule> {
  if (typeof window === "undefined") throw new Error("PDF.js requires a browser");
  modulePromise ??= import("pdfjs-dist").then((pdfjs) => {
    pdfjs.GlobalWorkerOptions.workerSrc = new URL(
      "pdfjs-dist/build/pdf.worker.min.mjs",
      import.meta.url,
    ).toString();
    return pdfjs;
  });
  return modulePromise;
}
```

Delete `getPaperFileBlob` and `getPaperPageRender`; add `getPaperPdfSource` using `getAccessToken()` without logging the token.

- [ ] **Step 4: Write failing multi-line coordinate conversion tests**

Mock a viewport whose `convertToViewportRectangle` returns reversed points for rotation. Assert the layer normalizes with `Math.min/Math.abs`, renders two `data-testid="pdf-citation-highlight"` nodes, and renders none when `location.pageNo !== pageNumber`.

Expected style calculation:

```ts
const [ax, ay, bx, by] = viewport.convertToViewportRectangle(rect);
return {
  left: Math.min(ax, bx),
  top: Math.min(ay, by),
  width: Math.abs(bx - ax),
  height: Math.abs(by - ay),
};
```

- [ ] **Step 5: Implement the pure highlight layer**

The component accepts:

```ts
type CitationHighlightLayerProps = {
  pageNumber: number;
  location: PdfLocation | null;
  viewport: Pick<PDFPageViewport, "convertToViewportRectangle">;
  onFirstRect?: (element: HTMLDivElement | null) => void;
};
```

Use absolute-positioned pixel values inside the page container; set `pointer-events: none`, `aria-hidden="true"`, stable keys from rect values plus index, and no manual Y-axis flip.

- [ ] **Step 6: Run tests and commit**

Run:

```powershell
npx vitest run src/tests/api.test.ts src/tests/CitationHighlightLayer.test.tsx
npx tsc --noEmit
```

Expected: PASS.

Commit:

```powershell
git add main/frontend/package.json main/frontend/package-lock.json main/frontend/src/lib main/frontend/src/types main/frontend/src/components/paper/pdf main/frontend/src/tests
git commit -m "feat(frontend): add PDF.js line highlight primitives"
```

---

