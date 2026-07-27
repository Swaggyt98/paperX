# PaperX AI 解析器 bbox 提取与全量重解析（实施计划）

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 按 `2026-07-27-ai-parser-bbox-design.md` 让 AI 解析器输出段落 bbox，全链路传递到 MySQL `paper_paragraphs.bbox_json`，触发全量重解析，使 Stage 3 真实端到端 bbox 叠加高亮可见。

**Tech Stack:** Python 3 + pypdf + pytest（AI 服务）；Java 21 + Spring Boot 3.4.1 + JUnit 5 + AssertJ（Backend）

---

## 阶段 1：AI parser bbox 提取

### Task 1: `ParsedParagraph` 加 bbox 字段

**Files:**
- Modify: `main/ai-service/app/parser/models.py`

- [ ] **Step 1: 写失败测试**

在 `main/ai-service/tests/test_parser_bbox.py` 新建（先用最小化测试骨架）：

```python
from app.parser.models import ParsedParagraph

def test_parsed_paragraph_has_bbox_field():
    p = ParsedParagraph(page_no=1, paragraph_index=0, text="hi", bbox=[0.0, 0.0, 10.0, 12.0])
    assert p.bbox == [0.0, 0.0, 10.0, 12.0]
```

- [ ] **Step 2: 跑测试看到失败**（`pytest tests/test_parser_bbox.py::test_parsed_paragraph_has_bbox_field`，期望 `TypeError: __init__() got an unexpected keyword argument 'bbox'`）

- [ ] **Step 3: 改 `models.py`**

```python
@dataclass(frozen=True)
class ParsedParagraph:
    page_no: int
    paragraph_index: int
    text: str
    bbox: list[float] | None = None
```

- [ ] **Step 4: 跑测试看到通过**

- [ ] **Step 5: Commit**

```bash
git add main/ai-service/app/parser/models.py main/ai-service/tests/test_parser_bbox.py
git commit -m "feat(parser): add bbox field to ParsedParagraph"
```

---

### Task 2: 准备 pypdf 测试 fixture

**Files:**
- Create: `main/ai-service/tests/fixtures/single_page.pdf`（含若干段已知文字）

- [ ] **Step 1: 用 PDFBox 工具或下载一个 1 页简单 PDF**

若环境无现成 PDF fixture，可下载 Creative Commons 公域 PDF，或用一个 minimal PDF（"%PDF-1.4\n%%EOF\n" 字节手工构造，但 pypdf 需要真 PDF）。

**推荐**：从 PDFBox 文档示例或 `https://www.africau.edu/images/default/sample.pdf` 下载一个 1 页样本保存到 `tests/fixtures/single_page.pdf`。

- [ ] **Step 2: 验证 fixture 可被 pypdf 读取**

在 `tests/test_parser_bbox.py` 加：

```python
from pypdf import PdfReader

def test_fixture_is_readable():
    reader = PdfReader("tests/fixtures/single_page.pdf")
    assert len(reader.pages) == 1
    text = reader.pages[0].extract_text()
    assert len(text.strip()) > 0
```

- [ ] **Step 3: 跑测试看到通过**

- [ ] **Step 4: 确认 fixture 提交**

```bash
git add main/ai-service/tests/fixtures/single_page.pdf
git commit -m "test(parser): add single_page.pdf fixture for bbox tests"
```

---

### Task 3: `FallbackPdfParser` pypdf 路径提取 bbox

**Files:**
- Modify: `main/ai-service/app/parser/provider.py`

- [ ] **Step 1: 写失败测试**

在 `tests/test_parser_bbox.py` 加：

```python
from app.parser.provider import FallbackPdfParser

def test_pypdf_path_produces_paragraph_bbox():
    parser = FallbackPdfParser()
    with open("tests/fixtures/single_page.pdf", "rb") as f:
        content = f.read()
    result = parser.parse(content)
    assert result.paragraph_count > 0
    for paragraph in result.paragraphs:
        if paragraph.text.strip():
            assert paragraph.bbox is not None, f"paragraph {paragraph.page_no}/{paragraph.paragraph_index} has no bbox"
            assert len(paragraph.bbox) == 4
            x0, y0, x1, y1 = paragraph.bbox
            assert x0 <= x1
            assert y0 <= y1
            assert x0 >= 0
            assert y0 >= 0
```

- [ ] **Step 2: 跑测试看到失败**（所有 paragraph bbox 为 None）

- [ ] **Step 3: 改 `provider.py`**

修改 `_parse_with_pypdf` 提取 words，修改 `_extract_paragraphs` 用 word bbox 合并：

```python
def _parse_with_pypdf(self, content: bytes) -> list[ParsedPage] | None:
    try:
        from pypdf import PdfReader
    except ModuleNotFoundError:
        return None

    reader = PdfReader(BytesIO(content))
    pages = []
    for index, page in enumerate(reader.pages):
        text = _normalize_text(page.extract_text() or "")
        words = page.extract_words()  # [{'text', 'x0', 'y0', 'x1', 'y1', ...}, ...]
        word_records = [
            (w["text"], float(w["x0"]), float(w["y0"]), float(w["x1"]), float(w["y1"]))
            for w in words
        ]
        pages.append(ParsedPage(
            page_no=index + 1,
            text=text,
            words=word_records,  # ParsedPage 加 words 字段
        ))
    return pages
```

`ParsedPage` 增加 `words: list[tuple[str, float, float, float, float]]` 字段。

`_extract_paragraphs` 改为：

```python
def _extract_paragraphs(pages: list[ParsedPage]) -> list[ParsedParagraph]:
    paragraphs: list[ParsedParagraph] = []
    for page in pages:
        page_words = list(page.words)
        cursor = 0
        for index, block in enumerate(_split_paragraphs(page.text)):
            consumed_text = []
            while cursor < len(page_words) and "".join(consumed_text).strip() != block.strip():
                consumed_text.append(page_words[cursor][0])
                cursor += 1
            if cursor < len(page_words) and "".join(consumed_text).strip() == block.strip():
                consumed = page_words[cursor - len(consumed_text):cursor]
                bbox = _merge_word_bboxes(consumed) if consumed else None
            else:
                bbox = None
            paragraphs.append(ParsedParagraph(
                page_no=page.page_no,
                paragraph_index=index,
                text=block,
                bbox=bbox,
            ))
    return paragraphs


def _merge_word_bboxes(words) -> list[float] | None:
    if not words:
        return None
    x0 = min(w[1] for w in words)
    y0 = min(w[2] for w in words)
    x1 = max(w[3] for w in words)
    y1 = max(w[4] for w in words)
    return [x0, y0, x1, y1]
```

`_parse_with_pdftotext` 路径不产生 words，`ParsedPage.words=[]`，段落 bbox=None。

- [ ] **Step 4: 跑测试看到通过**

- [ ] **Step 5: 跑 ai-service 全量 pytest 确认没回归**

```bash
cd E:\paperX\main\ai-service
python -m pytest -q
```

- [ ] **Step 6: Commit**

```bash
git add main/ai-service/app/parser/models.py main/ai-service/app/parser/provider.py main/ai-service/tests/test_parser_bbox.py
git commit -m "feat(parser): extract paragraph bbox from pypdf word positions"
```

---

## 阶段 2：AI → Backend callback payload

### Task 4: backend_client 序列化 bbox

**Files:**
- Modify: `main/ai-service/app/core/backend_client.py`

- [ ] **Step 1: 改 `report_success` payload**

```python
def report_success(self, parse_task_id: int, result: DocumentParseResult) -> None:
    payload = {
        "status": "SUCCEEDED",
        "pageCount": result.page_count,
        "paragraphCount": result.paragraph_count,
        "paragraphs": [
            {
                "pageNo": paragraph.page_no,
                "paragraphIndex": paragraph.paragraph_index,
                "text": paragraph.text,
                "bbox": paragraph.bbox,  # 新增
            }
            for paragraph in result.paragraphs
        ],
    }
    ...
```

- [ ] **Step 2: Commit**

```bash
git add main/ai-service/app/core/backend_client.py
git commit -m "feat(callback): include bbox in parse success payload"
```

---

## 阶段 3：Backend DTO + Repository

### Task 5: `PaperParseParagraphRequest` 加 bbox 字段

**Files:**
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperParseCallbackRequest.java`

- [ ] **Step 1: 改 record**

```java
record PaperParseParagraphRequest(
        Integer pageNo,
        Integer paragraphIndex,
        String text,
        List<Double> bbox
) {}
```

- [ ] **Step 2: Commit**

```bash
git add main/backend/src/main/java/com/paperx/paper/PaperParseCallbackRequest.java
git commit -m "feat(callback): add bbox field to PaperParseParagraphRequest"
```

---

### Task 6: `PaperRepository.replaceParagraphs` 写 bbox_json

**Files:**
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperRepository.java`

- [ ] **Step 1: 写失败测试**

在 `main/backend/src/test/java/com/paperx/paper/PaperParseCallbackBboxTest.java` 新建：

```java
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperParseCallbackBboxTest {

    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired ObjectMapper objectMapper;
    @MockBean PaperObjectStorage paperObjectStorage;
    @MockBean RabbitTemplate rabbitTemplate;

    @Test
    void callbackWritesBboxJsonForParagraphs() throws Exception {
        // setup：清库、插入 demo 用户、KB、paper、parse task
        // 调 callback API 携带 bbox=[100.0, 200.0, 300.0, 400.0]
        // 验证 paper_paragraphs.bbox_json = '[100.0, 200.0, 300.0, 400.0]'
    }
}
```

参考 `PaperParseCallbackApiTest` 的 setup 模式。

- [ ] **Step 2: 跑测试看到失败**

- [ ] **Step 3: 改 `PaperRepository.replaceParagraphs`**

```java
private void replaceParagraphs(Long paperId, List<PaperParseParagraphRequest> paragraphs) {
    jdbcTemplate.update("delete from paper_paragraphs where paper_id = ?", paperId);
    jdbcTemplate.batchUpdate(
            """
                    insert into paper_paragraphs
                    (paper_id, page_no, paragraph_index, text, bbox_json, created_at)
                    values (?, ?, ?, ?, ?, current_timestamp)
                    """,
            paragraphs,
            100,
            (statement, paragraph) -> {
                statement.setLong(1, paperId);
                statement.setInt(2, paragraph.pageNo());
                statement.setInt(3, paragraph.paragraphIndex());
                statement.setString(4, paragraph.text());
                if (paragraph.bbox() == null) {
                    statement.setNull(5, Types.OTHER);
                } else {
                    String json = objectMapper.writeValueAsString(paragraph.bbox());
                    statement.setString(5, json);
                }
            }
    );
}
```

需要给 `PaperRepository` 注入 `ObjectMapper`（Spring Boot 自动配置提供）。

- [ ] **Step 4: 跑测试看到通过**

- [ ] **Step 5: 跑全量 `mvn test` 没回归**

```bash
cd E:\paperX\main\backend
mvn test
```

- [ ] **Step 6: Commit**

```bash
git add main/backend/src/main/java/com/paperx/paper/PaperRepository.java main/backend/src/test/java/com/paperx/paper/PaperParseCallbackBboxTest.java
git commit -m "feat(repo): persist paragraph bbox_json in paper_paragraphs"
```

---

## 阶段 4：全量回归 + 重解析

### Task 7: 一次性重解析 SQL

**Files:**
- Create: `docs/scripts/reparse-all-parsed-papers.sql`

- [ ] **Step 1: 写 SQL**

```sql
-- 一次性脚本：给所有 PARSED 论文重新触发解析任务
-- 新 parser 会写入 bbox_json（如果 PDF 文本可词级提取）
-- Embedding 链路不重跑（向量与 bbox 无关）

INSERT INTO paper_parse_tasks (paper_id, status, created_at)
SELECT p.id, 'PENDING', current_timestamp
FROM papers p
WHERE p.status = 'PARSED'
  AND NOT EXISTS (
    SELECT 1 FROM paper_parse_tasks t
    WHERE t.paper_id = p.id AND t.status = 'PENDING'
  );

-- 查看待解析数量
SELECT COUNT(*) AS pending_count
FROM paper_parse_tasks
WHERE status = 'PENDING';
```

- [ ] **Step 2: 用户确认 AI Worker 已启动且 RabbitMQ 监听**

- [ ] **Step 3: 用户运行 SQL**

```bash
& "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" --protocol=TCP -h 127.0.0.1 -P 3307 -u paperx -ppaperx paperx < docs/scripts/reparse-all-parsed-papers.sql
```

- [ ] **Step 4: 等待 AI Worker 处理（监控 `paper_parse_tasks.status` 从 PENDING → SUCCEEDED）**

```sql
SELECT status, COUNT(*) FROM paper_parse_tasks GROUP BY status;
SELECT COUNT(*) AS paragraphs_with_bbox FROM paper_paragraphs WHERE bbox_json IS NOT NULL;
```

- [ ] **Step 5: 验证 bbox_json 已写入**

期望 `paragraphs_with_bbox` 大于 0（取决于 pypdf 能从多少 PDF 提取词级 bbox；扫描版 / 加密 PDF 可能仍是 NULL）。

- [ ] **Step 6: Commit SQL 文件**

```bash
git add docs/scripts/reparse-all-parsed-papers.sql
git commit -m "docs(scripts): add one-shot reparse SQL for parsed papers"
```

---

### Task 8: 全量回归 + 手动复验

- [ ] **Step 1: 前端 vitest**

```bash
cd E:\paperX\main\frontend
npx vitest run
```

Expected: 41/41 通过

- [ ] **Step 2: Backend mvn test**

```bash
cd E:\paperX\main\backend
mvn test
```

Expected: 全量通过（新增 `PaperParseCallbackBboxTest`）

- [ ] **Step 3: AI pytest**

```bash
cd E:\paperX\main\ai-service
python -m pytest -q
```

Expected: 全量通过

- [ ] **Step 4: 手动 QA 跳转 + bbox 高亮**

用户在浏览器手动操作：

1. 登录 `paperx_qa_owner`
2. 进 KB 3021 → 新建 QA 会话
3. 问 DINO 相关问题
4. 等 LLM 回答 + 引用
5. 展开引用 → 点击「查看论文位置」
6. **期望**：跳转论文详情页 + PDF 渲染为 PNG + **半透明 bbox 高亮矩形** + 第二个 callout "引用段落 X, Y, X2, Y2（PDF pt 坐标）" 可见

- [ ] **Step 5: 翻页验证 `CITE-E2E-002`**

翻到下一页：期望高亮消失，回到 iframe。

---

### Task 9: AGENTS.md 进度更新

**Files:**
- Modify: `E:\paperX\AGENTS.md`

- [ ] **Step 1: 改进度表 PDF 引用定位与高亮（v2）一行状态**

| 状态 | 功能 | 当前进度 | 相关记录 |
|---|---|---|---|
| 已完成 | PDF 引用定位与高亮（v2） | 三阶段全部完成且数据链通：AI parser 加 bbox 提取（pypdf 词级 bbox → 段落 bbox 合并）→ backend callback payload 加 bbox → `paper_paragraphs.bbox_json` 写入 → 一次性重解析脚本让所有 PARSED 论文重新跑解析。前端 `npx vitest run` 41/41；Backend `mvn test` 全量；AI `pytest` 全量；手动 QA 跳转验证 `CITE-E2E-001`（bbox 高亮渲染）+ `CITE-E2E-002`（翻页高亮消失）真实可见。 | `docs/superpowers/specs/2026-07-27-ai-parser-bbox-design.md`，`docs/superpowers/plans/2026-07-27-ai-parser-bbox.md` |

- [ ] **Step 2: Commit**

```bash
git add AGENTS.md
git commit -m "docs(agents): mark pdf citation highlight v2 fully complete with bbox"
```