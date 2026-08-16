### Task 5: Remove server-rendered PDF pages and PDFBox

**Files:**
- Delete: `main/backend/src/main/java/com/paperx/paper/PaperPageRenderer.java`
- Delete: `main/backend/src/main/java/com/paperx/paper/PaperPageRenderController.java`
- Delete: `main/backend/src/test/java/com/paperx/paper/PaperPageRendererTest.java`
- Delete: `main/backend/src/test/java/com/paperx/paper/PaperRenderApiTest.java`
- Delete: `main/backend/src/test/java/com/paperx/paper/SamplePdfFixture.java`
- Modify: `main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java`
- Modify: `main/backend/pom.xml`

**Interfaces:**
- Consumes: Task 4 Range endpoint as the sole PDF byte path。
- Produces: Backend with no PDFBox production/test dependency or PNG page endpoint。

- [ ] **Step 1: Add an absence gate before deletion**

Run and record the current matches:

```powershell
rg -n "PaperPageRenderer|PaperPageRenderController|org\.apache\.pdfbox|pages/.*/render" main/backend
```

Expected before change: renderer/controller/tests/pom matches.

- [ ] **Step 2: Delete the five obsolete files, remove four exception mappings and remove the Maven dependency**

Delete only PDFBox page-rendering code. In `GlobalExceptionHandler`, retain unrelated mappings and the Task 4 Range mapping. Remove exactly:

```xml
<dependency>
    <groupId>org.apache.pdfbox</groupId>
    <artifactId>pdfbox</artifactId>
    <version>3.0.3</version>
</dependency>
```

- [ ] **Step 3: Prove no active Backend reference remains**

Run:

```powershell
rg -n "PaperPageRenderer|PaperPageRenderController|org\.apache\.pdfbox|pages/.*/render" main/backend/src main/backend/pom.xml
```

Expected: no matches and `rg` exit code 1.

- [ ] **Step 4: Run the complete Backend suite and commit**

Run `mvn test`.

Expected: all Backend tests PASS.

Commit:

```powershell
git add main/backend
git commit -m "refactor(backend): remove PDFBox page rendering"
```

---

