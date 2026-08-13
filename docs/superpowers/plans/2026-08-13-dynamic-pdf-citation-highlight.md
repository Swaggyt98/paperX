# PaperX PDF.js 动态引用高亮 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 用 PDF.js 连续阅读器和解析端行级位置数据替换临时 bbox/单页 PNG 链路，实现多行引用高亮在连续滚动、缩放、容器变化和四向旋转下始终贴合原文。

**Architecture:** AI 服务通过 `ParserProvider` 输出解析器无关的 `PdfLocation`，本轮由 PyMuPDF 从 block/line/span 结构生成标准 PDF 用户空间中的逐行矩形。Spring Boot 校验并持久化段落位置，在生成引用时复制不可变位置快照，同时为 PDF.js 提供带鉴权的单区间 HTTP Range。Next.js 使用 `pdfjs-dist` 自建连续阅读器，每页共享同一 viewport 渲染 Canvas、Text Layer 和 Citation Highlight Layer，只激活可视页及相邻页。

**Tech Stack:** Python 3.11、PyMuPDF 1.28.0、FastAPI worker、Java 21、Spring Boot 3.4.1、MySQL JSON、MinIO 8.5.17、Next.js 15、React 19、TypeScript 5.7、pdfjs-dist 6.1.200、Vitest、Playwright。

## Global Constraints

- 网站和应用代码只能位于 `main/`，文档只能位于 `docs/`。
- Backend 保持模块化单体；AI 解析逻辑留在 `main/ai-service/app/parser/`。
- 统一位置坐标是未旋转 PDF 用户空间：左下角原点、point 单位、矩形 `[x0,y0,x1,y1]`。
- `sourceRotation` 只能是 `0/90/180/270`；实际页面尺寸来自 page box，不使用固定 `612×792`。
- 当前 schema、Python/Java/TypeScript 契约与活动测试不保留 `bbox` 字段、双写、回读或兼容迁移。
- 本轮只实现 PyMuPDF provider；MinerU 只能通过同一个 `ParserProvider`/`PdfLocation` 边界接入，不能渗透 Backend 或 Frontend。
- PDF.js Worker 与主包都固定为 `pdfjs-dist@6.1.200` 并从本地依赖提供，不使用 CDN，不引入 `react-pdf`。
- AI 依赖只在 `main/ai-service/requirements.txt` 维护；加入 `PyMuPDF==1.28.0` 后同步更新根目录 `SETUP.md`。
- 只支持单区间 Range：`bytes=start-end`、`bytes=start-`、`bytes=-suffixLength`；多区间和不可满足范围返回 `416`。
- 先写失败测试、确认失败原因、写最小实现、跑专项测试，再提交；不得顺带重构无关代码。
- 不修改或提交工作区中既有的 `EmptyState.tsx`、`ThreeColumnLayout.tsx` 和 `test-results*` 用户文件。

---

## File Map

### AI service

- Modify `main/ai-service/app/parser/models.py`: 定义不可变 `PdfLocation` 并把 `ParsedParagraph.bbox` 替换为 `location`。
- Modify `main/ai-service/app/parser/provider.py`: 用 `PyMuPDFParser` 替换 pypdf 字宽估算，保留 `ParserProvider` 协议。
- Modify `main/ai-service/app/core/rabbitmq_consumer.py`: 注入 `PyMuPDFParser`。
- Modify `main/ai-service/app/core/backend_client.py`: 回调序列化 `location`。
- Modify `main/ai-service/requirements.txt`: 删除 `pypdf`，加入 `PyMuPDF==1.28.0`。
- Replace `main/ai-service/tests/test_parser_bbox.py` with `main/ai-service/tests/test_parser_location.py`: 契约、坐标、多行、横向页、扫描页测试。
- Modify `main/ai-service/tests/test_fallback_pdf_parser.py`, `main/ai-service/tests/test_parse_worker.py`, `main/ai-service/tests/test_backend_client.py`: 改用新 provider/contract。

### Backend

- Modify `main/backend/src/main/resources/db/migration/V7__paper_paragraphs.sql`: `bbox_json` 改为 `location_json`。
- Modify `main/backend/src/main/resources/db/migration/V10__qa_schema.sql`: 引用快照列改为 `location_json`。
- Create `main/backend/src/main/java/com/paperx/paper/PdfLocation.java`: Java 位置 DTO。
- Create `main/backend/src/main/java/com/paperx/paper/PdfLocationValidator.java`: 有限数、边界、页码和旋转校验。
- Modify `main/backend/src/main/java/com/paperx/paper/PaperParseCallbackRequest.java`: paragraph 接收 `PdfLocation location`。
- Modify `main/backend/src/main/java/com/paperx/paper/PaperRepository.java`: 序列化/持久化 `location_json`。
- Replace `main/backend/src/test/java/com/paperx/paper/PaperParseCallbackBboxTest.java` with `PaperParseCallbackLocationTest.java`。
- Modify `main/backend/src/main/java/com/paperx/qa/QaRepository.java`: 从段落复制位置快照到引用。
- Modify `main/backend/src/main/java/com/paperx/citation/CitationRepository.java`, `CitationService.java`, `CitationResponse.java`: 从引用快照返回位置。
- Modify `main/backend/src/test/java/com/paperx/qa/QaMessageApiTest.java`, `main/backend/src/test/java/com/paperx/citation/CitationApiTest.java`: 验证快照和隔离。
- Create `main/backend/src/main/java/com/paperx/paper/HttpByteRange.java`: 单区间解析和值对象。
- Create `main/backend/src/main/java/com/paperx/paper/PaperRangeNotSatisfiableException.java`: 稳定 416 异常。
- Modify `main/backend/src/main/java/com/paperx/paper/PaperObjectStorage.java`, `MinioPaperObjectStorage.java`: offset/length 读取。
- Modify `main/backend/src/main/java/com/paperx/paper/PaperService.java`, `PaperDetailController.java`: 授权后的 200/206 响应。
- Modify `main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java`: `416` 与 `Content-Range: bytes */size`。
- Create `main/backend/src/test/java/com/paperx/paper/HttpByteRangeTest.java`; modify `PaperApiTest.java`。
- Delete `PaperPageRenderer.java`, `PaperPageRenderController.java`, `PaperPageRendererTest.java`, `PaperRenderApiTest.java`, `SamplePdfFixture.java` and remove PDFBox from `pom.xml`。

### Frontend

- Modify `main/frontend/package.json`, `package-lock.json`: 固定 `pdfjs-dist` 6.1.200。
- Create `main/frontend/src/lib/pdfjs.ts`: 客户端动态导入和本地 Worker 初始化。
- Modify `main/frontend/src/lib/api.ts`: 删除 blob/PNG API，提供带 Bearer token 的 PDF.js document source。
- Modify `main/frontend/src/types/index.ts`: 新 `PdfLocation` 与 `CitationDetail.location`。
- Create `main/frontend/src/components/paper/pdf/CitationHighlightLayer.tsx`: viewport 坐标转换和多行 DOM 高亮。
- Create `main/frontend/src/components/paper/pdf/PdfPageView.tsx`: Canvas/Text/Highlight 三层及 render cancellation。
- Create `main/frontend/src/components/paper/pdf/PdfToolbar.tsx`: 页码、缩放、适宽与旋转控制。
- Create `main/frontend/src/components/paper/PdfDocumentViewer.tsx`: 文档加载、连续滚动、可见页缓冲、引用跳转和错误状态。
- Modify `main/frontend/src/components/paper/PaperReaderLayout.tsx`, `main/frontend/src/app/papers/[id]/page.tsx`, `CitationCard.tsx`, `main/frontend/src/app/globals.css`。
- Create `main/frontend/src/tests/CitationHighlightLayer.test.tsx`, `PdfPageView.test.tsx`, `PdfDocumentViewer.test.tsx`, `main/frontend/src/tests/e2e/pdf-citation-highlight.spec.ts`。
- Delete `HighlightedPdfPage.tsx`, `PdfPreviewPanel.tsx`, `CitationMapPanel.tsx` and their obsolete tests。

### Documentation and project state

- Modify `docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md`: 把活动契约中的 bbox 更新为 `location.lineRects`。
- Modify the three superseded PDF highlight specs: 添加“已被 2026-08-13 设计取代”页首标记。
- Modify `SETUP.md`: 新依赖、Worker、Range、动态高亮验收和测试数据重建流程。
- Modify `AGENTS.md`: 仅在全量自动化与真实浏览器验收完成后新增“已完成”进度。

---

### Task 1: PyMuPDF 行级位置契约

**Files:**
- Modify: `main/ai-service/app/parser/models.py`
- Modify: `main/ai-service/app/parser/provider.py`
- Modify: `main/ai-service/app/core/rabbitmq_consumer.py`
- Modify: `main/ai-service/app/core/backend_client.py`
- Modify: `main/ai-service/requirements.txt`
- Delete: `main/ai-service/tests/test_parser_bbox.py`
- Create: `main/ai-service/tests/test_parser_location.py`
- Modify: `main/ai-service/tests/test_fallback_pdf_parser.py`
- Modify: `main/ai-service/tests/test_parse_worker.py`
- Modify: `main/ai-service/tests/test_backend_client.py`

**Interfaces:**
- Produces: `PdfLocation(page_no, page_width, page_height, source_rotation, line_rects)` and `PyMuPDFParser.parse(content) -> DocumentParseResult`。
- Consumes: raw PDF `bytes`; no Backend or MinerU types。

- [ ] **Step 1: Pin PyMuPDF and write the failing model/contract tests**

In `requirements.txt`, replace `pypdf` with:

```text
PyMuPDF==1.28.0
```

Create tests that construct the normalized contract and assert immutability-friendly tuple geometry:

```python
def test_parsed_paragraph_exposes_parser_independent_location() -> None:
    location = PdfLocation(
        page_no=1,
        page_width=612.0,
        page_height=792.0,
        source_rotation=0,
        line_rects=((72.0, 700.0, 240.0, 714.0),),
    )
    paragraph = ParsedParagraph(1, 0, "Traceable line", location)
    assert paragraph.location == location
    assert not hasattr(paragraph, "bbox")
```

- [ ] **Step 2: Run the model test and verify the old contract fails**

Run:

```powershell
conda activate paperx-ai
cd main/ai-service
python -m pytest tests/test_parser_location.py -q
```

Expected: FAIL because `PdfLocation` and `ParsedParagraph.location` do not exist.

- [ ] **Step 3: Implement the normalized dataclasses**

Use this public shape in `models.py`:

```python
PdfRect = tuple[float, float, float, float]

@dataclass(frozen=True)
class PdfLocation:
    page_no: int
    page_width: float
    page_height: float
    source_rotation: int
    line_rects: tuple[PdfRect, ...]

@dataclass(frozen=True)
class ParsedPage:
    page_no: int
    text: str

@dataclass(frozen=True)
class ParsedParagraph:
    page_no: int
    paragraph_index: int
    text: str
    location: PdfLocation | None = None
```

- [ ] **Step 4: Write parser tests for multiple lines, page geometry, rotation, two columns and image-only pages**

Build deterministic PDFs with PyMuPDF in the test itself. Assert exact invariants, not font-dependent pixel equality:

```python
def test_parser_returns_one_rect_per_text_line() -> None:
    content = make_pdf([
        (fitz.Rect(72, 72, 300, 120), "first line\nsecond line"),
    ])
    result = PyMuPDFParser().parse(content)
    location = result.paragraphs[0].location
    assert location is not None
    assert len(location.line_rects) == 2
    assert location.page_width == pytest.approx(612.0)
    assert location.page_height == pytest.approx(792.0)
    assert all(x1 > x0 and y1 > y0 for x0, y0, x1, y1 in location.line_rects)
```

Add separate assertions for `source_rotation == 90`, landscape width/height, left-column block ordering before right-column block, and `location is None` for an image-only page.

- [ ] **Step 5: Run parser tests and verify failure comes from the old pypdf implementation**

Run `python -m pytest tests/test_parser_location.py tests/test_fallback_pdf_parser.py -q`.

Expected: FAIL because `PyMuPDFParser` is absent and the current parser emits one estimated rectangle.

- [ ] **Step 6: Implement `PyMuPDFParser` with standard PDF coordinate conversion**

Keep `ParserProvider` unchanged and replace the estimation path with structured extraction:

```python
class PyMuPDFParser:
    def parse(self, content: bytes) -> DocumentParseResult:
        if not content.startswith(b"%PDF"):
            raise ValueError("input is not a PDF")
        document = fitz.open(stream=content, filetype="pdf")
        pages: list[ParsedPage] = []
        paragraphs: list[ParsedParagraph] = []
        for page_index, page in enumerate(document):
            page_no = page_index + 1
            blocks = page.get_text("dict", sort=True).get("blocks", [])
            page_text: list[str] = []
            paragraph_index = 0
            for block in blocks:
                if block.get("type") != 0:
                    continue
                lines = [line for line in block.get("lines", []) if _line_text(line)]
                text = "\n".join(_line_text(line) for line in lines).strip()
                if not text:
                    continue
                rects = tuple(_to_pdf_rect(page, line["bbox"]) for line in lines)
                location = PdfLocation(
                    page_no=page_no,
                    page_width=float(page.cropbox.width),
                    page_height=float(page.cropbox.height),
                    source_rotation=int(page.rotation),
                    line_rects=rects,
                )
                paragraphs.append(ParsedParagraph(page_no, paragraph_index, text, location))
                page_text.append(text)
                paragraph_index += 1
            pages.append(ParsedPage(page_no, "\n\n".join(page_text)))
        return DocumentParseResult(
            page_count=len(pages),
            paragraph_count=len(paragraphs),
            pages=pages,
            paragraphs=paragraphs,
            parse_quality="OK" if paragraphs else "LOW",
        )

def _line_text(line: dict) -> str:
    return "".join(str(span.get("text", "")) for span in line.get("spans", [])).strip()

def _to_pdf_rect(page: fitz.Page, bbox: tuple[float, float, float, float]) -> PdfRect:
    rect = fitz.Rect(bbox) * ~page.transformation_matrix
    return (float(rect.x0), float(rect.y0), float(rect.x1), float(rect.y1))
```

Import with `import pymupdf as fitz`. Open the document with `with fitz.open(stream=content, filetype="pdf") as document:` so success and failure paths both close native resources. Do not retain `_TEXT_WIDTH_FACTOR`, `_estimate_bbox`, `_merge_run_bboxes`, pypdf visitor runs or `pdftotext` coordinate guesses.

- [ ] **Step 7: Switch the worker and callback payload to the new contract**

Inject `PyMuPDFParser()` in `RabbitMqParseConsumer`. Serialize location exactly as:

```python
def _location_payload(location: PdfLocation | None) -> dict[str, object] | None:
    if location is None:
        return None
    return {
        "pageNo": location.page_no,
        "pageWidth": location.page_width,
        "pageHeight": location.page_height,
        "sourceRotation": location.source_rotation,
        "lineRects": [list(rect) for rect in location.line_rects],
    }
```

The paragraph payload key must be `"location"`; assert `"bbox" not in paragraph_payload` in `test_backend_client.py`.

- [ ] **Step 8: Run AI专项 and commit**

Run:

```powershell
python -m pytest tests/test_parser_location.py tests/test_fallback_pdf_parser.py tests/test_parse_worker.py tests/test_backend_client.py -q
```

Expected: all selected tests PASS.

Commit:

```powershell
git add main/ai-service
git commit -m "feat(ai): extract line-level PDF locations"
```

---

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

### Task 3: Immutable QA citation location snapshots

**Files:**
- Modify: `main/backend/src/main/java/com/paperx/qa/QaRepository.java`
- Modify: `main/backend/src/main/java/com/paperx/citation/CitationRepository.java`
- Modify: `main/backend/src/main/java/com/paperx/citation/CitationService.java`
- Modify: `main/backend/src/main/java/com/paperx/citation/CitationResponse.java`
- Modify: `main/backend/src/test/java/com/paperx/qa/QaMessageApiTest.java`
- Modify: `main/backend/src/test/java/com/paperx/citation/CitationApiTest.java`

**Interfaces:**
- Consumes: validated paragraph `location_json` from Task 2。
- Produces: `GET /api/v1/citations/{citationId}` with nullable `PdfLocation location` copied from `qa_citations.location_json`。

- [ ] **Step 1: Write failing snapshot tests**

Insert a paragraph with location A, generate an answer citation, then update the paragraph to location B. Assert the stored citation and API still return A:

```java
assertThat(objectMapper.readTree(jdbcTemplate.queryForObject(
        "select location_json from qa_citations where message_id=?",
        String.class, messageId))).isEqualTo(locationA);

mockMvc.perform(get("/api/v1/citations/{id}", citationId)
        .header("Authorization", "Bearer " + token))
        .andExpect(jsonPath("$.location.lineRects[0][0]").value(72.0));
```

Keep existing owner/other-user assertions and add `jsonPath("$.location").doesNotExist()` for a citation whose snapshot is SQL NULL.

- [ ] **Step 2: Run the citation tests and verify the current query returns paragraph state**

Run `mvn '-Dtest=QaMessageApiTest,CitationApiTest' test`.

Expected: FAIL because the old repository stores/selects `bbox_json` and `CitationRepository` reads `pp` instead of the citation snapshot.

- [ ] **Step 3: Rename QA internal records and copy `location_json` during insert**

Change `ParagraphCandidate` and `ValidatedCitation` property `bboxJson` to `locationJson`. Use:

```sql
select pp.id as paragraph_id, pp.page_no, pp.text, pp.location_json,
       p.id as paper_id, p.original_filename
```

and:

```sql
insert into qa_citations
(message_id, paper_id, paragraph_id, page_no, quote_text, location_json, support_claim, citation_label)
values (?, ?, ?, ?, ?, cast(? as json), ?, ?)
```

- [ ] **Step 4: Return the citation-owned snapshot**

`CitationRepository.find` must select `c.quote_text` and `c.location_json`, while retaining the paragraph join only for same-paper and ownership integrity. Return:

```java
public record CitationResponse(
        Long citationId,
        String quoteText,
        Long paperId,
        String paperTitle,
        Long paragraphId,
        Integer pageNo,
        PdfLocation location
) {}
```

Deserialize with `objectMapper.readValue(locationJson, PdfLocation.class)`; a malformed stored value throws `IllegalStateException("Stored citation location is invalid.", exception)`.

- [ ] **Step 5: Run QA/citation tests and commit**

Run `mvn '-Dtest=QaMessageApiTest,CitationApiTest,QaSessionApiTest' test`.

Expected: PASS, including snapshot immutability and cross-user rejection.

Commit:

```powershell
git add main/backend/src/main/java/com/paperx/qa main/backend/src/main/java/com/paperx/citation main/backend/src/test/java/com/paperx/qa main/backend/src/test/java/com/paperx/citation
git commit -m "feat(citation): snapshot line-level PDF locations"
```

---

### Task 4: Authenticated single-range PDF streaming

**Files:**
- Create: `main/backend/src/main/java/com/paperx/paper/HttpByteRange.java`
- Create: `main/backend/src/main/java/com/paperx/paper/PaperRangeNotSatisfiableException.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperObjectStorage.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/MinioPaperObjectStorage.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperService.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperDetailController.java`
- Modify: `main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java`
- Create: `main/backend/src/test/java/com/paperx/paper/HttpByteRangeTest.java`
- Modify: `main/backend/src/test/java/com/paperx/paper/PaperApiTest.java`

**Interfaces:**
- Produces: `HttpByteRange.parse(header,size)`, `PaperObjectStorage.openRange(objectKey,offset,length)` and 200/206/416 HTTP behavior。

- [ ] **Step 1: Write pure range parser tests**

Cover these exact cases for a 100-byte object:

```java
assertThat(HttpByteRange.parse("bytes=10-19", 100)).isEqualTo(new HttpByteRange(10, 19));
assertThat(HttpByteRange.parse("bytes=90-", 100)).isEqualTo(new HttpByteRange(90, 99));
assertThat(HttpByteRange.parse("bytes=-10", 100)).isEqualTo(new HttpByteRange(90, 99));
assertThatThrownBy(() -> HttpByteRange.parse("bytes=100-110", 100))
        .isInstanceOf(PaperRangeNotSatisfiableException.class);
assertThatThrownBy(() -> HttpByteRange.parse("bytes=0-1,4-5", 100))
        .isInstanceOf(PaperRangeNotSatisfiableException.class);
```

Also reject missing numbers, negative syntax, end-before-start, zero suffix, non-`bytes` unit and size `<= 0`.

- [ ] **Step 2: Run parser tests and verify class absence**

Run `mvn '-Dtest=HttpByteRangeTest' test`.

Expected: compilation FAIL because the range value object does not exist.

- [ ] **Step 3: Implement the minimal range value object**

The public record exposes this complete parser:

```java
public record HttpByteRange(long start, long end) {
    private static final Pattern SINGLE_RANGE = Pattern.compile("^bytes=(\\d*)-(\\d*)$");

    long length() { return end - start + 1; }

    static HttpByteRange parse(String header, long size) {
        if (size <= 0 || header == null || header.contains(",")) {
            throw new PaperRangeNotSatisfiableException(size);
        }
        Matcher matcher = SINGLE_RANGE.matcher(header.trim());
        if (!matcher.matches() || (matcher.group(1).isEmpty() && matcher.group(2).isEmpty())) {
            throw new PaperRangeNotSatisfiableException(size);
        }
        try {
            if (matcher.group(1).isEmpty()) {
                long suffixLength = Long.parseLong(matcher.group(2));
                if (suffixLength <= 0) throw new PaperRangeNotSatisfiableException(size);
                return new HttpByteRange(Math.max(0, size - suffixLength), size - 1);
            }
            long start = Long.parseLong(matcher.group(1));
            long requestedEnd = matcher.group(2).isEmpty()
                    ? size - 1
                    : Long.parseLong(matcher.group(2));
            if (start >= size || requestedEnd < start) {
                throw new PaperRangeNotSatisfiableException(size);
            }
            return new HttpByteRange(start, Math.min(requestedEnd, size - 1));
        } catch (NumberFormatException exception) {
            throw new PaperRangeNotSatisfiableException(size);
        }
    }
}
```

`PaperRangeNotSatisfiableException` stores `long fileSize()` so the exception handler can emit `Content-Range: bytes */<size>` without querying storage again.

- [ ] **Step 4: Write failing MVC tests for full and partial responses**

Assert full requests return `200`, `Accept-Ranges: bytes`, `Content-Length`, inline filename and bytes. Assert all three valid Range forms return `206`, correct `Content-Range`, exact body bytes, and call:

```java
verify(paperObjectStorage).openRange(objectKey, expectedStart, expectedLength);
```

Assert invalid/multiple ranges return `416` with `Content-Range: bytes */14`. Retain 403 and 404 tests so authorization happens before storage access.

- [ ] **Step 5: Add offset/length MinIO reads**

Extend the interface:

```java
InputStream openRange(String objectKey, long offset, long length);
```

Use MinIO's request builder without buffering the entire object:

```java
return minioClient.getObject(GetObjectArgs.builder()
        .bucket(bucket)
        .object(objectKey)
        .offset(offset)
        .length(length)
        .build());
```

- [ ] **Step 6: Implement authorized 200/206 responses**

Accept `@RequestHeader(value = HttpHeaders.RANGE, required = false) String range`. `PaperService` must load `FileAccess`, verify owner, parse only after authorization, then open either the full stream or exact range. Return an `OpenPaperFile` containing nullable `HttpByteRange range`.

Controller headers:

```java
headers.setAcceptRanges(List.of("bytes"));
headers.setContentLength(file.responseLength());
if (file.range() != null) {
    headers.set(HttpHeaders.CONTENT_RANGE,
            "bytes %d-%d/%d".formatted(file.range().start(), file.range().end(), file.fileSize()));
}
return new ResponseEntity<>(new InputStreamResource(file.stream()), headers,
        file.range() == null ? HttpStatus.OK : HttpStatus.PARTIAL_CONTENT);
```

- [ ] **Step 7: Map 416 and run Backend streaming tests**

Exception handler returns an empty body, status 416, `Accept-Ranges: bytes`, and `Content-Range: bytes */size`.

Run `mvn '-Dtest=HttpByteRangeTest,PaperApiTest' test`.

Expected: PASS.

- [ ] **Step 8: Commit**

```powershell
git add main/backend/src/main/java/com/paperx/paper main/backend/src/main/java/com/paperx/common main/backend/src/test/java/com/paperx/paper
git commit -m "feat(paper): stream authenticated PDF byte ranges"
```

---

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

## Final Verification Checklist

- [ ] `python -m pytest -q` passes in `paperx-ai`.
- [ ] `mvn test` passes on Java 21.
- [ ] `npx vitest run`, `npx tsc --noEmit`, `npm run build` and `npm run test:e2e` pass on Node 22.
- [ ] Valid 200/206/416 PDF responses and ownership isolation are covered.
- [ ] Multi-line highlights stay within the target page and within 3 CSS px of Text Layer lines across required scales and rotations.
- [ ] Only visible and adjacent pages retain effective Canvas/Text Layer resources.
- [ ] Active source, tests, schema and dependencies contain no old bbox/PDFBox/PNG/iframe path.
- [ ] `SETUP.md`, TDD wording, superseded design banners and `AGENTS.md` status match the verified state.
- [ ] Local PaperX test data is removed across MySQL/MinIO/Milvus/graph storage and `paperx_qa_owner` can log in.
