### Task 2: Backend location schema、validation and paragraph persistence

**Files:**
- Modify: `main/backend/src/main/resources/db/migration/V7__paper_paragraphs.sql`
- Modify: `main/backend/src/main/resources/db/migration/V10__qa_schema.sql`
- Create: `main/backend/src/main/java/com/paperx/paper/PdfLocation.java`
- Create: `main/backend/src/main/java/com/paperx/paper/PdfLocationValidator.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperParseCallbackRequest.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperRepository.java`
- Delete: `main/backend/src/test/java/com/paperx/paper/PaperParseCallbackBboxTest.java`
- Create: `main/backend/src/test/java/com/paperx/paper/PaperParseCallbackLocationTest.java`
- Modify: `docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md`

**Interfaces:**
- Consumes: Task 1 callback `location` JSON。
- Produces: `PdfLocation` Java record and validated `paper_paragraphs.location_json`。

- [ ] **Step 1: Rewrite the two baseline columns and update active TDD wording**

Change only the development baselines:

```sql
-- V7
location_json json null,

-- V10
location_json json null,
```

Update `PARSER-INT-002`, `CITE-API-001`, `CITE-E2E-001` and `CITE-E2E-002` so their expected result names `location.lineRects`, not bbox.

- [ ] **Step 2: Write failing callback tests for valid and invalid locations**

Use the existing internal callback setup. A valid body contains:

```java
Map<String, Object> location = Map.of(
        "pageNo", 1,
        "pageWidth", 612.0,
        "pageHeight", 792.0,
        "sourceRotation", 0,
        "lineRects", List.of(
                List.of(72.0, 700.0, 300.0, 714.0),
                List.of(72.0, 682.0, 250.0, 696.0)));
```

Assert `location_json` equals the submitted tree. Parameterize invalid cases: page mismatch, non-positive page size, rotation `45`, NaN/Infinity, rectangle length other than four, reverse edges, negative coordinate, `x1 > pageWidth`, and `y1 > pageHeight`. Each invalid callback must return the existing stable invalid-callback response and leave paragraph count zero.

- [ ] **Step 3: Run the callback tests and verify they fail on the bbox DTO**

Run:

```powershell
cd main/backend
mvn '-Dtest=PaperParseCallbackLocationTest,PaperParseCallbackApiTest' test
```

Expected: FAIL because `location` is ignored and `location_json` is absent.

- [ ] **Step 4: Define the Java DTO and deterministic validator**

Create:

```java
public record PdfLocation(
        Integer pageNo,
        Double pageWidth,
        Double pageHeight,
        Integer sourceRotation,
        List<List<Double>> lineRects
) {}
```

Validator contract:

```java
static void validate(PdfLocation location, int paragraphPageNo) {
    if (location == null) return;
    require(location.pageNo() != null && location.pageNo() == paragraphPageNo);
    require(finitePositive(location.pageWidth()) && finitePositive(location.pageHeight()));
    require(Set.of(0, 90, 180, 270).contains(location.sourceRotation()));
    require(location.lineRects() != null && !location.lineRects().isEmpty());
    for (List<Double> rect : location.lineRects()) {
        require(rect != null && rect.size() == 4 && rect.stream().allMatch(PdfLocationValidator::finite));
        double x0 = rect.get(0), y0 = rect.get(1), x1 = rect.get(2), y1 = rect.get(3);
        require(x0 >= 0 && y0 >= 0 && x1 > x0 && y1 > y0);
        require(x1 <= location.pageWidth() && y1 <= location.pageHeight());
    }
}
```

Implement `require` as `if (!condition) throw new IllegalArgumentException("PDF location is invalid.");` so the existing global mapping returns `400 REQUEST_INVALID`; do not introduce a second public error code.

- [ ] **Step 5: Persist only validated `location_json`**

Change `PaperParseParagraphRequest` to `PdfLocation location`. Validate every paragraph before `replaceParagraphs`, then use:

```sql
insert into paper_paragraphs
(paper_id, page_no, paragraph_index, text, location_json, created_at)
values (?, ?, ?, ?, ?, current_timestamp)
```

Serialize null with `Types.OTHER`; otherwise serialize `paragraph.location()` once with the shared `ObjectMapper`. Error text must say `location`, not bbox.

- [ ] **Step 6: Verify callback persistence and blank-schema migrations**

Run:

```powershell
mvn '-Dtest=PaperParseCallbackLocationTest,PaperParseCallbackApiTest,PaperInternalApiTest' test
```

Expected: PASS. Also assert through `information_schema.columns` that both `location_json` columns exist and neither table has a `bbox_json` column.

- [ ] **Step 7: Commit**

```powershell
git add main/backend/src/main/resources/db/migration main/backend/src/main/java/com/paperx/paper main/backend/src/test/java/com/paperx/paper docs/TDD
git commit -m "feat(backend): persist validated PDF locations"
```

---

