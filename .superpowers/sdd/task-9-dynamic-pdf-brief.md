### Task 9: Browser acceptance、documentation、legacy cleanup and local data reset

**Files:**
- Create: `main/frontend/src/tests/e2e/pdf-citation-highlight.spec.ts`
- Modify: `docs/superpowers/specs/2026-07-25-citation-pdf-highlight-design.md`
- Modify: `docs/superpowers/specs/2026-07-27-citation-pdf-highlight-v2-design.md`
- Modify: `docs/superpowers/specs/2026-07-27-ai-parser-bbox-design.md`
- Modify: `SETUP.md`
- Modify after acceptance: `AGENTS.md`

**Interfaces:**
- Consumes: completed Tasks 1–8。
- Produces: automated browser proof, reproducible setup/reset instructions, clean local stores, one verified login account and accurate progress status。

- [ ] **Step 1: Add deterministic Playwright coverage**

Mock login/paper/citation/PDF routes and serve a deterministic multi-page PDF. Test must:

```ts
await page.goto("/papers/4001?page=3&paragraphId=7001&citationId=6301");
await expect(page.getByTestId("pdf-page-3")).toBeInViewport();
await expect(page.getByTestId("pdf-page-3").getByTestId("pdf-citation-highlight")).toHaveCount(2);
await expect(page.getByTestId("pdf-page-2").getByTestId("pdf-citation-highlight")).toHaveCount(0);
```

For 50/100/150/200% and 0/90/180/270°, compare each highlight bounding box with the corresponding Text Layer line box and require every edge delta `<= 3` CSS pixels. Scroll away and back; assert the highlight remains attached and the page placeholder height does not change. Add a 100-page mocked document test that asserts effective Canvas dimensions exist only for visible and adjacent pages.

- [ ] **Step 2: Run focused and full Playwright suites**

Run:

```powershell
cd main/frontend
npx playwright test src/tests/e2e/pdf-citation-highlight.spec.ts
npm run test:e2e
```

Expected: all Playwright tests PASS.

- [ ] **Step 3: Mark superseded decision documents**

Add this banner directly under each old title:

```markdown
> 已被 `docs/superpowers/specs/2026-08-13-dynamic-pdf-citation-highlight-design.md` 取代；本文仅保留用于历史决策追溯，不再作为当前实现依据。
```

- [ ] **Step 4: Rewrite the PDF sections in `SETUP.md`**

Document exact versions and commands:

```powershell
conda activate paperx-ai
cd main/ai-service
python -m pip install -e .
python -c "import pymupdf; print(pymupdf.__doc__)"

cd ../frontend
npm install
npm run build
```

Remove the react-pdf/pdfjs failure fallback paragraph and all PDFBox setup. State that PDF.js uses authenticated Range requests and a local worker. Add the real-browser checklist for continuous scroll, text selection, multi-line highlight, scales `50/100/150/200%`, rotations `0/90/180/270°`, landscape page, 100-page memory release and no cross-page highlight.

- [ ] **Step 5: Run all automated verification before destructive cleanup**

Run from the correct environments:

```powershell
cd main/backend
mvn test

conda activate paperx-ai
cd ../ai-service
python -m pytest -q

cd ../frontend
npx vitest run
npx tsc --noEmit
npm run build
npm run test:e2e
```

Expected: every command PASS. Record exact pass counts in the eventual `AGENTS.md` row.

- [ ] **Step 6: Inventory local data and account identity before cleanup**

With Docker running, execute read-only inventory first:

```powershell
cd main
$inventorySql = @'
SELECT u.id, u.username, GROUP_CONCAT(r.code ORDER BY r.code) AS roles,
       COUNT(DISTINCT kb.id) AS knowledge_bases,
       COUNT(DISTINCT p.id) AS papers
FROM users u
LEFT JOIN user_roles ur ON ur.user_id = u.id
LEFT JOIN roles r ON r.id = ur.role_id
LEFT JOIN knowledge_bases kb ON kb.owner_id = u.id
LEFT JOIN papers p ON p.owner_id = u.id
GROUP BY u.id, u.username
ORDER BY u.id;
'@
$inventorySql | docker compose exec -T mysql sh -lc 'mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE"'
```

Record only username and roles in the local acceptance report; never copy password hashes, access tokens or API keys.

- [ ] **Step 7: Exercise the product deletion chain, then rebuild all test volumes**

Log in through `POST /api/v1/auth/login`, list owned knowledge bases, call `DELETE /api/v1/knowledge-bases/{id}` for each, and poll every returned `/api/v1/deletion-jobs/{jobId}` until the job is `COMPLETED`, every check has `deleted=true`, and every `errorMessage` is null. Verify MySQL business counts are zero and MinIO/Milvus deletion checks succeeded.

After that verification, stop application processes and rebuild the local stores:

```powershell
cd main
docker compose down -v
docker compose up -d
docker compose ps
```

This step is authorized only for the local PaperX test Compose project described by the inventory. Resolve `docker compose ls` and `docker compose config --services` immediately before execution; do not run it against another project.

- [ ] **Step 8: Recreate one login account through the documented BCrypt path**

Use the `paperx_qa_owner` SQL from `SETUP.md`, assigning the recorded role rows if the account previously had roles. Start Backend so Flyway builds the corrected blank schema first. Then verify:

```powershell
$body = @{ username = "paperx_qa_owner"; password = "paperx-local-qa" } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "http://127.0.0.1:8080/api/v1/auth/login" -ContentType "application/json" -Body $body
```

Expected: response contains non-empty access and refresh tokens. Do not print or commit their values.

- [ ] **Step 9: Perform real PDF visual acceptance**

Upload a real multi-line academic PDF with the recreated account, wait for parse/vector status, ask a question that yields a citation, click “查看论文位置”, and manually verify every item from Step 4. Capture screenshots under the already-ignored test-results location; do not commit uploaded PDFs or screenshots unless explicitly requested.

- [ ] **Step 10: Run the no-residual gate**

Run:

```powershell
rg -n "bbox_json|ParsedParagraph.*bbox|paragraph\.bbox|citationBbox|CitationDetail.*bbox|PaperPageRenderer|PaperPageRenderController|HighlightedPdfPage|PdfPreviewPanel|CitationMapPanel|getPaperPageRender|org\.apache\.pdfbox|<iframe" main/ai-service main/backend main/frontend/src main/frontend/package.json main/backend/pom.xml
```

Expected: no matches. Historical specs are excluded deliberately and carry the superseded banner.

- [ ] **Step 11: Update progress only after every gate passes**

Add an `AGENTS.md` row with date `2026-08-13`, status `已完成（自动化 + 真实浏览器验收通过）`, exact AI/Backend/Frontend/Playwright pass counts, Range/rotation/scale/manual acceptance, local data cleanup result, recreated account username, design path and implementation commit range. If external services prevent Steps 7–9, record `实现完成，真实数据清理/浏览器验收待完成` instead of claiming completion.

- [ ] **Step 12: Final documentation commit**

```powershell
git add SETUP.md AGENTS.md docs/TDD docs/superpowers/specs main/frontend/src/tests/e2e/pdf-citation-highlight.spec.ts
git commit -m "docs: finalize dynamic PDF highlight acceptance"
```

---

