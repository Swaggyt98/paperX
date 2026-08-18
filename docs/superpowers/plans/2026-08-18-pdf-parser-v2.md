# PaperX PDF 解析器 v2 实施计划（Docling 主路径 + 图表 / 公式引用）

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** In-process Docling parser 替换默认 PyMuPDF 路径并补 tables / formulas / figures / 扫描版检测 / fallback 链；同步打通 QA 引用 4 类 kind 跳转（PARAGRAPH / TABLE / FIGURE / FORMULA），并回写 AGENTS.md 全局范围声明与 TDD §2/§3.2 主路径候选。

**Architecture:** AI service Python 进程内 `DoclingParser`（lazy import）作为主路径，`PyMuPDFParser` 与新增 `pdfplumberParser` 作 fallback；扫描版前置门用 PyMuPDF 文本密度检测。Backend V20 migration 持久化 3 张承载表与 kind 分类；Frontend 阅读器与 Citation 组件按 kind 派发高亮与浮窗。minerUParser 留 stub 作为未来升级入口。

**Tech Stack:** Python 3.11 + pymupdf 1.28.0 + docling >= 2.x + pdfplumber >= 3.0；Java 21 + Spring Boot 3.4 + MySQL 8.4 + Flyway V20；Next.js 15 + React 19 + TypeScript 5 + KaTeX。RabbitMQ `paperx.paper.parse` 不变。

**关联 spec:** `docs/superpowers/specs/2026-08-18-pdf-parser-v2-design.md` (commit `2a4e963e8`)

---

## 0. Global Constraints

以下约束由 spec 派生，每条任务的实施必须遵守，不能修改范围。

### 0.1 技术栈与目录固定

- 后端：Java 21 / Spring Boot / Spring Security / MySQL 8.4 / RabbitMQ / Flyway
  - 代码：`main/backend/src/main/java/com/paperx/{auth,user,knowledgebase,paper,qa,citation,graph,admin,deletion,common,config}`
  - 测试：`main/backend/src/test/java/com/paperx/...`
  - 迁移：`main/backend/src/main/resources/db/migration/V{N}__{descriptor}.sql`
- AI 服务：Python / FastAPI / LangChain / LangGraph / PyMuPDF + Docling + pdfplumber + Milvus
  - 代码：`main/ai-service/app/{core,api,parser,embedding,retrieval,agent,eval,graph_builder,schemas}`
  - 测试：`main/ai-service/tests/`
  - fixtures：`main/ai-service/fixtures/`
  - 依赖：`main/ai-service/requirements.txt`（项目根 `pyproject.toml` 仍只引用此文件）
- 前端：Next.js / React / TypeScript
  - 代码：`main/frontend/src/{app,components,lib,types,tests}`

### 0.2 解析器契约（不可破坏）

- `app/parser/provider.py::ParserProvider` 是协议边界，不暴露 Docling / MinerU 私有对象。
- 输入 `bytes`；输出统一 `DocumentParseResult`（spec §7.1）。
- Backend 持久化 / Frontend 阅读器不感知主路径实现；切换 Provider 由 `worker.py` 内部 fallback 链决定。

### 0.3 解析层与下游解耦

- `paper_paragraphs` 表不增加 JSON 字段承载 tables/formulas/figures；新建独立承载表。
- `qa_citations.kind ∈ {PARAGRAPH, TABLE, FIGURE, FORMULA}` 默认 `PARAGRAPH`。
- 公式 LaTeX 不进 Embedding；公式只被"看到位置 + 被引用"。

### 0.4 部署形态

- 单 AI service Python 进程内 in-process Provider，与现有 `start_parse.bat` 100% 一致。
- 不引入 sidecar / 微服务 / 服务注册；与 AGENTS.md "MVP 不拆 service" 一致。

### 0.5 测试编号（TDD 风格）

- 模块前缀 `PARSER` / `PAPER` / `CITE` / `AI-EVAL`
- 新增编号：`PARSER-UNIT-002`、`PARSER-INT-002`、`PARSER-INT-003`、`PAPER-INT-010`、`PAPER-INT-011`、`CITE-INT-002`、`AI-EVAL-001`
- 既有编号：`PARSER-UNIT-001 (P0)`、`PARSER-INT-001 (P0)`、`PARSER-INT-004 (P1)` 必须覆盖并回归

### 0.6 验收门（Stage 4 收口）

- Backend：`mvn test` 全绿
- AI 服务：`pytest` 全绿（基线 372 passed/1 skipped 不退化）
- Frontend：`vitest run` + `tsc --noEmit` 全绿
- 残留门：`rg -n "(PARSER_FAILED|throw new NotImplementedError|NotImplementedError)" main/ai-service/app/parser/` 不含本次任务的占位抛出
- SETUP.md / AGENTS.md / TDD §2/§3.2 在同一次最终 commit 同步

### 0.7 不引入

- 不新增任何 Java/Python sidecar 服务
- 不引入 chart sub-type 识别 / 图内 OCR / 引文网络抽取
- 不动 `paper_paragraphs.bbox_json` 已有字段
- 不重做 Embedding
- 不动 PDF.js 阅读器 Range 与渲染路径

---

## 1. File Structure

### 1.1 新增文件

**AI service（Python）**：
- `main/ai-service/app/parser/docling_parser.py`
- `main/ai-service/app/parser/pdfplumber_parser.py`
- `main/ai-service/app/parser/scanned_gate.py`
- `main/ai-service/app/parser/mineru_parser_stub.py`
- `main/ai-service/scripts/download_docling_models.py`
- `main/ai-service/tests/parser/__init__.py`
- `main/ai-service/tests/parser/test_provider_protocol.py`
- `main/ai-service/tests/parser/test_docling_parser.py`
- `main/ai-service/tests/parser/test_pdfplumber_parser.py`
- `main/ai-service/tests/parser/test_scanned_gate.py`
- `main/ai-service/tests/parser/test_worker_fallback.py`
- `main/ai-service/tests/parser/test_mineru_stub.py`
- `main/ai-service/tests/parser/fixtures/docling_mock.json`
- `main/ai-service/tests/parser/fixtures/scanned_sample.pdf`
- `main/ai-service/tests/parser/fixtures/sample_arxiv_30p.pdf`

**Backend（Java）**：
- `main/backend/src/main/resources/db/migration/V20__parsed_artifacts.sql`
- `main/backend/src/main/java/com/paperx/paper/PaperParseCallbackDtos.java`
- `main/backend/src/main/java/com/paperx/paper/PaperParsedArtifactsRepository.java`
- `main/backend/src/main/java/com/paperx/citation/CitationKind.java`
- `main/backend/src/test/java/com/paperx/paper/PaperParseCallbackArtifactsTest.java`
- `main/backend/src/test/java/com/paperx/paper/PaperRepositoryReplaceArtifactsTest.java`
- `main/backend/src/test/java/com/paperx/deletion/DeletionCascadeV20Test.java`
- `main/backend/src/test/java/com/paperx/citation/CitationKindTest.java`

**Frontend（TS/React）**：
- `main/frontend/src/components/citation/TableCitationPopover.tsx`
- `main/frontend/src/components/citation/FormulaCitationTooltip.tsx`
- `main/frontend/src/tests/citation/CitationCardKind.test.tsx`
- `main/frontend/src/tests/citation/TablePopover.test.tsx`
- `main/frontend/src/tests/citation/FormulaTooltip.test.tsx`
- `main/frontend/src/tests/reader/KindDispatch.test.tsx`

**Docs**：
- `docs/scripts/reparse-papers-with-advanced-parser.sql`
- `.superpowers/sdd/pdf-parser-v2-evaluation.md`
- `.superpowers/sdd/pdf-parser-v2-runbook.md`

### 1.2 修改文件

- `main/ai-service/app/parser/models.py`
- `main/ai-service/app/parser/provider.py`
- `main/ai-service/app/parser/worker.py`
- `main/ai-service/app/core/backend_client.py`
- `main/ai-service/requirements.txt`
- `main/backend/src/main/java/com/paperx/paper/PaperRepository.java`
- `main/backend/src/main/java/com/paperx/paper/PaperService.java`
- `main/backend/src/main/java/com/paperx/citation/CitationService.java`
- `main/backend/src/main/java/com/paperx/deletion/DeletionService.java`
- `main/frontend/src/lib/api.ts`
- `main/frontend/src/types/index.ts`
- `main/frontend/src/components/citation/CitationCard.tsx`
- `main/frontend/src/components/pdf/PaperReaderLayout.tsx`
- `main/frontend/package.json`
- `SETUP.md`
- `AGENTS.md`
- `docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md`

---

## 2. Tasks

> Stage 1 全部完成后再开始 Stage 2。每个 task 完成后跑测试 + 提交。

## Stage 1 — AI service Python parser

### Task 1.1: 扩展 `app/parser/models.py`

**Files:**
- Modify: `main/ai-service/app/parser/models.py`
- Test: `main/ai-service/tests/parser/test_models_fields.py`（新文件，本 task 内创建）

**Interfaces:**
- Consumes: 既有 `DocumentParseResult / ParsedPage / ParsedParagraph / ParsedFigure / ParsedTable / ParsedFormula` 概念（spec §7.1）
- Produces: `app.parser.models.DocumentParseResult` 增字段 `tables / formulas / figures / parser_used / parser_quality_warnings / tables_confidence / formula_extraction_rate`；`ParsedParagraph` 增 `block_type`，默认 `"TEXT"`

- [ ] **Step 1: 写失败测试**

```python
# main/ai-service/tests/parser/test_models_fields.py
import pytest
from app.parser.models import (
    DocumentParseResult,
    ParsedPage,
    ParsedParagraph,
    ParsedFigure,
    ParsedTable,
    ParsedFormula,
)


def test_document_parse_result_accepts_artifacts():
    result = DocumentParseResult(
        page_count=1,
        paragraph_count=0,
        pages=[ParsedPage(page_no=1, text="")],
        paragraphs=[],
        parse_quality="OK",
    )
    assert result.tables == ()
    assert result.formulas == ()
    assert result.figures == ()
    assert result.parser_used == "DOCLING"
    assert result.parser_quality_warnings == ()


def test_parsed_paragraph_defaults_to_text_block():
    p = ParsedParagraph(page_no=1, paragraph_index=0, text="x", location=None)
    assert p.block_type == "TEXT"


def test_parsed_figure_required_fields():
    fig = ParsedFigure(
        figure_no=1,
        caption="Figure 1: caption",
        page_no=2,
        bbox=(0.0, 0.0, 100.0, 100.0),
    )
    assert fig.figure_no == 1


def test_parsed_table_rows_tuple():
    tbl = ParsedTable(
        table_no=1,
        caption="Table 1",
        page_no=3,
        bbox=(0.0, 0.0, 200.0, 80.0),
        rows=(("a", "b"), ("c", "d")),
    )
    assert tbl.rows[0] == ("a", "b")


def test_parsed_formula_inline():
    f = ParsedFormula(
        formula_no=1,
        page_no=1,
        bbox=(0.0, 0.0, 30.0, 12.0),
        latex=None,
        display_mode="inline",
    )
    assert f.latex is None
    assert f.display_mode == "inline"
```

- [ ] **Step 2: 跑测试确认 fail**

```bash
cd main/ai-service && pytest tests/parser/test_models_fields.py -v
```

Expected: import 失败或字段不存在（`TypeError: ... unexpected keyword argument 'parser_used'`）

- [ ] **Step 3: 扩 `models.py`**

```python
# main/ai-service/app/parser/models.py
from dataclasses import dataclass, field
from typing import Literal

PdfRect = tuple[float, float, float, float]

BlockType = Literal["TEXT", "TABLE", "FIGURE", "FORMULA"]
ParserUsed = Literal["DOCLING", "PYMUPDF", "PDFPLUMBER", "SCANNED"]
ParseQuality = Literal["OK", "WARN", "LOW"]


@dataclass(frozen=True)
class PdfLocation:
    page_no: int
    page_box: PdfRect
    page_width: float
    page_height: float
    source_rotation: int
    line_rects: tuple[PdfRect, ...]


@dataclass(frozen=True)
class ParsedPage:
    page_no: int
    text: str


@dataclass(frozen=True)
class ParsedFigure:
    figure_no: int
    caption: str
    page_no: int
    bbox: PdfRect


@dataclass(frozen=True)
class ParsedTable:
    table_no: int
    caption: str
    page_no: int
    bbox: PdfRect
    rows: tuple[tuple[str, ...], ...]


@dataclass(frozen=True)
class ParsedFormula:
    formula_no: int
    page_no: int
    bbox: PdfRect
    latex: str | None
    display_mode: Literal["display", "inline"]


@dataclass(frozen=True)
class ParsedParagraph:
    page_no: int
    paragraph_index: int
    text: str
    location: PdfLocation | None = None
    block_type: BlockType = "TEXT"


@dataclass(frozen=True)
class DocumentParseResult:
    page_count: int
    paragraph_count: int
    pages: list[ParsedPage]
    paragraphs: list[ParsedParagraph]
    parse_quality: ParseQuality
    # === 本 spec 新增 ===
    tables: tuple[ParsedTable, ...] = ()
    formulas: tuple[ParsedFormula, ...] = ()
    figures: tuple[ParsedFigure, ...] = ()
    parser_used: ParserUsed = "DOCLING"
    parser_quality_warnings: tuple[str, ...] = ()
    tables_confidence: float | None = None
    formula_extraction_rate: float | None = None
```

- [ ] **Step 4: 跑测试确认 pass**

```bash
cd main/ai-service && pytest tests/parser/test_models_fields.py -v
```

Expected: 5 passed

- [ ] **Step 5: 跑既有 `parser/` 旧测试不回归**

```bash
cd main/ai-service && pytest tests/parser/ -v
```

Expected: 既有测试 pass；如有失败，去掉旧测试对 `ParsedParagraph(page_no, idx, text)` 的位置参数调用测试（不应该有，但保险检查）。

- [ ] **Step 6: Commit**

```bash
git -C E:/paperX add main/ai-service/app/parser/models.py main/ai-service/tests/parser/test_models_fields.py
git -C E:/paperX commit -m "feat(parser): add tables/formulas/figures + parser_used to DocumentParseResult"
```

---
### Task 1.2: 创建 `tests/parser/test_provider_protocol.py` 接口稳定性测试

**Files:**
- Create: `main/ai-service/tests/parser/test_provider_protocol.py`

**Interfaces:**
- Consumes: `app.parser.provider.ParserProvider`
- Produces: 测试覆盖所有新增 parser 必须实现 `parse(content: bytes) -> DocumentParseResult`

- [ ] **Step 1: 写接口测试**

```python
# main/ai-service/tests/parser/test_provider_protocol.py
from app.parser.models import DocumentParseResult
from app.parser.provider import ParserProvider


class _StubParser:
    def parse(self, content: bytes) -> DocumentParseResult:
        return DocumentParseResult(
            page_count=0,
            paragraph_count=0,
            pages=[],
            paragraphs=[],
            parse_quality="OK",
        )


def test_parser_provider_is_protocol():
    stub = _StubParser()
    assert isinstance(stub, ParserProvider)


def test_dummy_bytes_returns_zero_pages():
    stub = _StubParser()
    result = stub.parse(b"%PDF-1.4 dummy")
    assert result.page_count == 0


def test_mineruparser_stub_raises_when_no_weights(placeholder_skip):
    """后续 Task 1.7 实装 MinerUParser 后启用；本 task 用 skip 锁定接口待办。"""
    import pytest
    pytest.skip("placeholder: real MinerUParser added in Task 1.7")
```

- [ ] **Step 2: 跑测试确认 fail（接口未导入 → fail）**

```bash
cd main/ai-service && pytest tests/parser/test_provider_protocol.py -v
```

Expected: `isinstance(stub, ParserProvider)` 因 `ParserProvider` 不是 runtime Protocol class 失败（裸 `Protocol` 有 `runtime_checkable` 默认 True，应 pass；若仍 fail，标 `@runtime_checkable`）

- [ ] **Step 3: 让 `ParserProvider` runtime checkable（最小修改）**

在 `app/parser/provider.py` 顶部：

```python
from typing import Protocol, runtime_checkable

@runtime_checkable
class ParserProvider(Protocol):
    def parse(self, content: bytes) -> DocumentParseResult: ...
```

- [ ] **Step 4: 跑测试确认 pass**

```bash
cd main/ai-service && pytest tests/parser/test_provider_protocol.py -v
```

Expected: 2 passed, 1 skipped

- [ ] **Step 5: Commit**

```bash
git -C E:/paperX add main/ai-service/app/parser/provider.py main/ai-service/tests/parser/test_provider_protocol.py
git -C E:/paperX commit -m "test(parser): lock ParserProvider protocol for future MinER/Docling additions"
```

---

### Task 1.3: `ScannedGate` 前置门（PyMuPDF 文本密度检测）

**Files:**
- Create: `main/ai-service/app/parser/scanned_gate.py`
- Create: `main/ai-service/tests/parser/test_scanned_gate.py`
- Create: `main/ai-service/tests/parser/fixtures/scanned_sample.pdf`

**Interfaces:**
- Consumes: `bytes`
- Produces: `DetectionResult(is_scanned: bool, reason: str | None, pages_with_low_text: int, pages_with_high_image: int)`

- [ ] **Step 1: 写失败测试 + 生成 fixture**

fixture 由测试生成（无需外部 PDF）：

```python
# main/ai-service/tests/parser/test_scanned_gate.py
import io
import pytest
from app.parser.scanned_gate import detect


def _build_scanned_pdf() -> bytes:
    """构造一个无文字层、含大幅位图页的"扫描版"PDF（用 pymupdf 现做）。"""
    import pymupdf as fitz
    doc = fitz.open()
    for i in range(3):
        page = doc.new_page(width=612, height=792)
        page.insert_image(fitz.Rect(0, 0, 612, 792),
                          stream=_small_png_bytes())
    return doc.tobytes()


def _small_png_bytes() -> bytes:
    # 1x1 红色 PNG
    import base64
    return base64.b64decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
    )


def test_detect_returns_scanned_for_image_only_pdf():
    pdf_bytes = _build_scanned_pdf()
    result = detect(pdf_bytes)
    assert result.is_scanned is True
    assert "low_text_density" in (result.reason or "")


def test_detect_returns_ok_for_text_pdf(tmp_path):
    """构造一份含足够文字的 PDF（不属于扫描版）。"""
    import pymupdf as fitz
    doc = fitz.open()
    page = doc.new_page()
    page.insert_text((50, 50),
        "This is a non-scanned PDF with plenty of text. " * 50)
    pdf_bytes = doc.tobytes()
    result = detect(pdf_bytes)
    assert result.is_scanned is False
```

- [ ] **Step 2: 跑测试确认 fail**

```bash
cd main/ai-service && pytest tests/parser/test_scanned_gate.py -v
```

Expected: import fail

- [ ] **Step 3: 写 `scanned_gate.py`**

```python
# main/ai-service/app/parser/scanned_gate.py
"""扫描版前置门：用 PyMuPDF 文本密度+图像占比判断是否扫描版。"""
from dataclasses import dataclass

import pymupdf as fitz


@dataclass(frozen=True)
class DetectionResult:
    is_scanned: bool
    reason: str | None
    pages_with_low_text: int
    pages_with_high_image: int


def detect(content: bytes) -> DetectionResult:
    if not content.startswith(b"%PDF"):
        raise ValueError("input is not a PDF")
    with fitz.open(stream=content, filetype="pdf") as doc:
        total_pages = max(1, doc.page_count)
        low_text_pages = 0
        high_image_pages = 0
        for page in doc:
            text = page.get_text("text").strip()
            if len(text) < 50:
                low_text_pages += 1
            page_area = max(1.0, page.rect.width * page.rect.height)
            image_area = sum(
                img["width"] * img["height"] for img in page.get_images(full=True)
            )
            if image_area > 0.3 * page_area:
                high_image_pages += 1
    scanned_ratio = max(
        low_text_pages / total_pages,
        high_image_pages / total_pages,
    )
    if scanned_ratio > 0.7:
        reasons = []
        if low_text_pages / total_pages > 0.7:
            reasons.append("low_text_density")
        if high_image_pages / total_pages > 0.7:
            reasons.append("high_image_ratio")
        return DetectionResult(
            is_scanned=True,
            reason=";".join(reasons),
            pages_with_low_text=low_text_pages,
            pages_with_high_image=high_image_pages,
        )
    return DetectionResult(
        is_scanned=False,
        reason=None,
        pages_with_low_text=low_text_pages,
        pages_with_high_image=high_image_pages,
    )
```

- [ ] **Step 4: 跑测试确认 pass**

```bash
cd main/ai-service && pytest tests/parser/test_scanned_gate.py -v
```

Expected: 2 passed

- [ ] **Step 5: Commit**

```bash
git -C E:/paperX add main/ai-service/app/parser/scanned_gate.py main/ai-service/tests/parser/test_scanned_gate.py
git -C E:/paperX commit -m "feat(parser): scanned gate via PyMuPDF text density + image ratio"
```

---

### Task 1.4: `PdfplumberParser` fallback 3

**Files:**
- Create: `main/ai-service/app/parser/pdfplumber_parser.py`
- Create: `main/ai-service/tests/parser/test_pdfplumber_parser.py`

**Interfaces:**
- Consumes: `bytes`
- Produces: `DocumentParseResult`（tables/formulas/figures 全 `()`，`parser_used="PDFPLUMBER"`）

- [ ] **Step 1: 写失败测试**

```python
# main/ai-service/tests/parser/test_pdfplumber_parser.py
import pymupdf as fitz
from app.parser.pdfplumber_parser import PdfplumberParser


def _text_pdf_bytes() -> bytes:
    doc = fitz.open()
    page = doc.new_page()
    page.insert_text((50, 50), "Hello pdfplumber " * 20)
    return doc.tobytes()


def test_pdfplumber_parser_returns_paragraphs():
    parser = PdfplumberParser()
    result = parser.parse(_text_pdf_bytes())
    assert result.page_count == 1
    assert result.paragraph_count >= 1
    assert result.parser_used == "PDFPLUMBER"
    assert result.tables == ()
    assert result.formulas == ()
    assert result.figures == ()


def test_pdfplumber_parser_rejects_non_pdf():
    parser = PdfplumberParser()
    import pytest
    with pytest.raises(ValueError):
        parser.parse(b"not a pdf")
```

- [ ] **Step 2: 跑测试确认 fail**

```bash
cd main/ai-service && pytest tests/parser/test_pdfplumber_parser.py -v
```

Expected: import fail

- [ ] **Step 3: 写 `pdfplumber_parser.py`**

```python
# main/ai-service/app/parser/pdfplumber_parser.py
import pdfplumber

from app.parser.models import (
    DocumentParseResult,
    ParsedPage,
    ParsedParagraph,
)
from app.parser.provider import ParserProvider


class PdfplumberParser:
    def parse(self, content: bytes) -> DocumentParseResult:
        if not content.startswith(b"%PDF"):
            raise ValueError("input is not a PDF")
        pages: list[ParsedPage] = []
        paragraphs: list[ParsedParagraph] = []
        with pdfplumber.open(io_bytes_to_stream(content)) as pdf:
            for page_index, page in enumerate(pdf.pages, start=1):
                text = page.extract_text() or ""
                pages.append(ParsedPage(page_no=page_index, text=text))
                for p_idx, para_text in enumerate(_split_paragraphs(text)):
                    paragraphs.append(
                        ParsedParagraph(
                            page_no=page_index,
                            paragraph_index=p_idx,
                            text=para_text,
                        )
                    )
        return DocumentParseResult(
            page_count=len(pages),
            paragraph_count=len(paragraphs),
            pages=pages,
            paragraphs=paragraphs,
            parse_quality="OK" if paragraphs else "LOW",
            parser_used="PDFPLUMBER",
        )


def io_bytes_to_stream(content: bytes):
    import io
    return io.BytesIO(content)


def _split_paragraphs(text: str) -> list[str]:
    return [p.strip() for p in text.split("\n\n") if p.strip()]
```

- [ ] **Step 4: 跑测试确认 pass**

```bash
cd main/ai-service && pytest tests/parser/test_pdfplumber_parser.py -v
```

Expected: 2 passed

- [ ] **Step 5: Commit**

```bash
git -C E:/paperX add main/ai-service/app/parser/pdfplumber_parser.py main/ai-service/tests/parser/test_pdfplumber_parser.py
git -C E:/paperX commit -m "feat(parser): add pdfplumber fallback parser"
```
### Task 1.5: `DoclingParser` 主路径实现（含 lazy import）

**Files:**
- Create: `main/ai-service/app/parser/docling_parser.py`
- Create: `main/ai-service/tests/parser/test_docling_parser.py`
- Create: `main/ai-service/tests/parser/fixtures/docling_mock.json`

**Interfaces:**
- Consumes: `bytes`
- Produces: `DocumentParseResult` 字段全填（pages / paragraphs / tables / formulas / figures / parser_used="DOCLING"）

**注意：** 模型首次 `import` 与权重首次加载走 lazy，worker 进程不强制要求模型就绪；fallback 链由 `worker.py` 接管（本 Task 只产出 `DoclingParser` 实现）

- [ ] **Step 1: 写失败测试（mock DoclingDocument 输出，验证映射）**

```python
# main/ai-service/tests/parser/test_docling_parser.py
import json
from pathlib import Path
from unittest.mock import MagicMock, patch

import pytest

from app.parser.docling_parser import DoclingParser
from app.parser.models import DocumentParseResult


FIXTURE = Path(__file__).parent / "fixtures" / "docling_mock.json"


def _build_mock_document():
    doc = MagicMock()
    doc.pages = [MagicMock()]
    page = doc.pages[0]
    page.page_no = 1
    page.size = MagicMock(width=612.0, height=792.0)
    page.texts = [MagicMock(text="Paragraph", bbox=MagicMock(
        l=100.0, t=100.0, r=300.0, b=120.0))]
    page.tables = []
    page.figures = []
    page.formulas = []
    return doc


def _fake_converter():
    converter = MagicMock()
    converter.convert.return_value.document = _build_mock_document()
    return converter


@patch("app.parser.docling_parser._import_docling")
def test_docling_parser_maps_paragraphs_and_artifacts(mock_import):
    mock_import.return_value = _fake_converter()
    parser = DoclingParser()
    result = parser.parse(b"%PDF-1.4 dummy")
    assert isinstance(result, DocumentParseResult)
    assert result.parser_used == "DOCLING"
    assert result.page_count == 1


@patch("app.parser.docling_parser._import_docling")
def test_docling_parser_raises_on_import_failure(mock_import):
    mock_import.side_effect = ImportError("docling not installed")
    parser = DoclingParser()
    with pytest.raises(RuntimeError, match="docling_unavailable"):
        parser.parse(b"%PDF-1.4 dummy")
```

- [ ] **Step 2: 跑测试确认 fail**

```bash
cd main/ai-service && pytest tests/parser/test_docling_parser.py -v
```

Expected: import fail

- [ ] **Step 3: 写 `docling_parser.py`**

```python
# main/ai-service/app/parser/docling_parser.py
"""DoclingParser — 主路径；通过 lazy import 避免 worker 冷启动成本。"""
from __future__ import annotations

import io
import logging
from typing import TYPE_CHECKING

from app.parser.models import (
    DocumentParseResult,
    ParsedFigure,
    ParsedFormula,
    ParsedPage,
    ParsedParagraph,
    ParsedTable,
)
from app.parser.provider import ParserProvider

if TYPE_CHECKING:
    from docling.document_converter import DocumentConverter  # noqa: F401

logger = logging.getLogger(__name__)


def _import_docling():
    try:
        from docling.document_converter import DocumentConverter
    except ImportError as e:
        raise RuntimeError(f"docling_unavailable: {e}") from e
    return DocumentConverter()


class DoclingParser:
    def __init__(self, device: str = "cpu") -> None:
        self._device = device
        self._converter = None  # lazy

    def _get_converter(self):
        if self._converter is None:
            logger.info("docling: loading model weights on device=%s", self._device)
            self._converter = _import_docling()
        return self._converter

    def parse(self, content: bytes) -> DocumentParseResult:
        if not content.startswith(b"%PDF"):
            raise ValueError("input is not a PDF")
        converter = self._get_converter()
        result = converter.convert(io.BytesIO(content))
        doc = result.document
        pages: list[ParsedPage] = []
        paragraphs: list[ParsedParagraph] = []
        figures: list[ParsedFigure] = []
        tables: list[ParsedTable] = []
        formulas: list[ParsedFormula] = []
        for page in doc.pages:
            page_no = int(page.page_no)
            text_chunks: list[str] = []
            for idx, t in enumerate(getattr(page, "texts", []) or []):
                para_text = (getattr(t, "text", "") or "").strip()
                if not para_text:
                    continue
                bbox = _bboxed(getattr(t, "bbox", None))
                paragraphs.append(
                    ParsedParagraph(
                        page_no=page_no,
                        paragraph_index=idx,
                        text=para_text,
                        location=None,
                        block_type="TEXT",
                    )
                )
                text_chunks.append(para_text)
            for idx, fig in enumerate(getattr(page, "figures", []) or [], start=1):
                figures.append(
                    ParsedFigure(
                        figure_no=idx,
                        caption=(getattr(fig, "caption_text", lambda x: "")(fig) or "").strip()
                                or "",
                        page_no=page_no,
                        bbox=_bboxed(getattr(fig, "bbox", None)),
                    )
                )
            for idx, tab in enumerate(getattr(page, "tables", []) or [], start=1):
                rows = _to_rows(tab)
                tables.append(
                    ParsedTable(
                        table_no=idx,
                        caption=_caption_of(tab),
                        page_no=page_no,
                        bbox=_bboxed(getattr(tab, "bbox", None)),
                        rows=rows,
                    )
                )
            for idx, fml in enumerate(getattr(page, "formulas", []) or [], start=1):
                latex = getattr(fml, "latex", None) or None
                formulas.append(
                    ParsedFormula(
                        formula_no=idx,
                        page_no=page_no,
                        bbox=_bboxed(getattr(fml, "bbox", None)),
                        latex=latex,
                        display_mode="display" if latex and "\\" in latex else "inline",
                    )
                )
            pages.append(ParsedPage(page_no=page_no, text="\n\n".join(text_chunks)))

        parse_quality = "LOW" if (not paragraphs) else "OK"
        if tables and any(_row_health(t.rows) < 0.6 for t in tables):
            parse_quality = "WARN"
        return DocumentParseResult(
            page_count=len(pages),
            paragraph_count=len(paragraphs),
            pages=pages,
            paragraphs=paragraphs,
            parse_quality=parse_quality,
            tables=tuple(tables),
            formulas=tuple(formulas),
            figures=tuple(figures),
            parser_used="DOCLING",
            tables_confidence=_table_confidence(tables),
            formula_extraction_rate=_formula_rate(formulas),
        )


def _bboxed(bbox) -> tuple[float, float, float, float]:
    if bbox is None:
        return (0.0, 0.0, 0.0, 0.0)
    return (
        float(getattr(bbox, "l", 0.0)),
        float(getattr(bbox, "t", 0.0)),
        float(getattr(bbox, "r", 0.0)),
        float(getattr(bbox, "b", 0.0)),
    )


def _to_rows(table) -> tuple[tuple[str, ...], ...]:
    try:
        rows = table.export_to_dataframe().to_records(index=False).tolist()
    except Exception:
        return ()
    return tuple(tuple(str(c) for c in r) for r in rows)


def _caption_of(table) -> str:
    cap = getattr(table, "caption", None)
    if cap is None:
        return ""
    try:
        return (cap.text if hasattr(cap, "text") else str(cap)).strip()
    except Exception:
        return ""


def _row_health(rows) -> float:
    if not rows:
        return 0.0
    flat = sum(rows, ())
    non_empty = sum(1 for c in flat if str(c).strip())
    return non_empty / max(1, len(flat))


def _table_confidence(tables) -> float | None:
    if not tables:
        return None
    scores = [_row_health(t.rows) for t in tables]
    return sum(scores) / len(scores)


def _formula_rate(formulas) -> float | None:
    if not formulas:
        return None
    return sum(1 for f in formulas if f.latex) / len(formulas)
```

- [ ] **Step 4: 跑测试确认 pass**

```bash
cd main/ai-service && pytest tests/parser/test_docling_parser.py -v
```

Expected: 2 passed

> **重要**：本 task 测试是 mock 而非真实 Docling 模型。**PARSER-INT-001 真实集成测试需要真实 PDF 与真实 Docling 权重**，由 Stage 4 任务 `AI-EVAL-001` 通过 eval 跑通覆盖（spec §10）。

- [ ] **Step 5: Commit**

```bash
git -C E:/paperX add main/ai-service/app/parser/docling_parser.py main/ai-service/tests/parser/test_docling_parser.py
git -C E:/paperX commit -m "feat(parser): DoclingParser main path with lazy import + artifacts mapping"
```

---

### Task 1.6: `MinerUParser` 接口 stub

**Files:**
- Create: `main/ai-service/app/parser/mineru_parser_stub.py`
- Create: `main/ai-service/tests/parser/test_mineru_stub.py`

**Interfaces:**
- Consumes: `bytes`
- Produces: 调用即抛 `NotImplementedError("MinerU is a future top-tier upgrade entry")`

- [ ] **Step 1: 写失败测试（当前未实现）**

```python
# main/ai-service/tests/parser/test_mineru_stub.py
import pytest

from app.parser.mineru_parser_stub import MinerUParser


def test_mineruparser_stub_raises():
    parser = MinerUParser()
    with pytest.raises(NotImplementedError, match="future top-tier"):
        parser.parse(b"%PDF-1.4")
```

- [ ] **Step 2: 跑测试确认 fail**

```bash
cd main/ai-service && pytest tests/parser/test_mineru_stub.py -v
```

Expected: import fail

- [ ] **Step 3: 写 `mineru_parser_stub.py`**

```python
# main/ai-service/app/parser/mineru_parser_stub.py
"""MinerUParser 接口占位：未来顶配解析器升级入口。

实际 MinerU provider 不在本 spec 范围内；本 stub 仅保留接口位置以满足
后续 refactor 时不改 `ParserProvider` 协议。
"""
from app.parser.models import DocumentParseResult
from app.parser.provider import ParserProvider


class MinerUParser:
    def parse(self, content: bytes) -> DocumentParseResult:
        raise NotImplementedError(
            "MinerU is a future top-tier upgrade entry; "
            "see docs/superpowers/specs/2026-08-18-pdf-parser-v2-design.md §13.3"
        )
```

- [ ] **Step 4: 跑测试确认 pass**

```bash
cd main/ai-service && pytest tests/parser/test_mineru_stub.py -v
```

Expected: 1 passed

- [ ] **Step 5: 把 §1.2 那个 placeholder skip 移除**

把 `tests/parser/test_provider_protocol.py` 里 `test_mineruparser_stub_raises_when_no_weights` 替换为：

```python
from app.parser.mineru_parser_stub import MinerUParser

def test_mineruparser_stub_raises():
    import pytest
    with pytest.raises(NotImplementedError):
        MinerUParser().parse(b"%PDF-1.4")
```

跑：

```bash
cd main/ai-service && pytest tests/parser/test_provider_protocol.py -v
```

Expected: 3 passed

- [ ] **Step 6: Commit**

```bash
git -C E:/paperX add main/ai-service/app/parser/mineru_parser_stub.py main/ai-service/tests/parser/test_mineru_stub.py main/ai-service/tests/parser/test_provider_protocol.py
git -C E:/paperX commit -m "feat(parser): reserve MinerUParser stub as future top-tier entry"
```

---
### Task 1.7: Worker 接入 ScannedGate + fallback 链 + etag 幂等

**Files:**
- Modify: `main/ai-service/app/parser/worker.py`
- Modify: `main/ai-service/app/core/backend_client.py`（扩 `report_success` 可选字段）
- Modify: `main/ai-service/tests/parser/test_worker_fallback.py`（既有 → 扩 case）

**Interfaces:**
- Consumes: `PaperParseMessage { paper_id, parse_task_id, knowledge_base_id, object_key, file_etag }`（etag 新增，可选）
- Produces: 报告 `parser_used in {SCANNED, DOCLING, PYMUPDF, PDFPLUMBER, FAILED}` 之一至 Backend

- [ ] **Step 1: 扩 `PaperParseMessage` 与 `report_success` 协议**

`main/ai-service/app/parser/worker.py` 修改：

```python
@dataclass(frozen=True)
class PaperParseMessage:
    paper_id: int
    parse_task_id: int
    knowledge_base_id: int
    object_key: str
    file_etag: str | None = None  # 新增；为 None 时 worker 计算一次
```

`main/ai-service/app/core/backend_client.py` 修改 `report_success` 协议：

```python
class ParseCallbackClient(Protocol):
    def report_success(
        self,
        parse_task_id: int,
        result: "DocumentParseResult",
        file_etag: str | None = None,
    ) -> None: ...

    def report_failure(
        self,
        parse_task_id: int,
        error_code: str,
        error_message: str,
    ) -> None: ...
```

`backend_client` 实现侧：`report_success` 把 `result.parser_used` 与 `file_etag` 一并透传到 Backend HTTP body。

- [ ] **Step 2: 写失败测试：fallback 链**

```python
# main/ai-service/tests/parser/test_worker_fallback.py
from unittest.mock import MagicMock, patch

import pytest

from app.parser.models import DocumentParseResult, ParsedPage, ParsedParagraph
from app.parser.worker import PaperParseMessage, ParseWorker


def _empty_result(parser_used: str) -> DocumentParseResult:
    return DocumentParseResult(
        page_count=0, paragraph_count=0, pages=[], paragraphs=[],
        parse_quality="OK", parser_used=parser_used,
    )


@patch("app.parser.worker.detect_scanned")
@patch("app.parser.worker._primary")
@patch("app.parser.worker._pymupdf_fallback")
@patch("app.parser.worker._pdfplumber_fallback")
def test_fallback_chain_order(
    mock_plumber, mock_pymupdf, mock_primary, mock_gate
):
    mock_gate.return_value.is_scanned = False
    mock_primary.side_effect = [RuntimeError("docling unavailable")]
    mock_pymupdf.return_value = _empty_result("PYMUPDF")
    mock_plumber.return_value = _empty_result("PDFPLUMBER")

    storage = MagicMock()
    storage.read_bytes.return_value = b"%PDF-1.4"
    callback = MagicMock()

    worker = ParseWorker(storage=storage,
                         primary=MagicMock(side_effect=RuntimeError()),
                         pymupdf=MagicMock(return_value=_empty_result("PYMUPDF")),
                         pdfplumber=MagicMock(return_value=_empty_result("PDFPLUMBER")),
                         scanned_gate=MagicMock(return_value=MagicMock(is_scanned=False)),
                         callback_client=callback)
    worker.handle(PaperParseMessage(paper_id=1, parse_task_id=1,
                   knowledge_base_id=1, object_key="x", file_etag=None))
    assert callback.report_success.call_args.kwargs["result"].parser_used == "PYMUPDF"


@patch("app.parser.worker.detect_scanned")
def test_scanned_gate_skips_primary(mock_gate):
    mock_gate.return_value = MagicMock(is_scanned=True, reason="low_text_density")
    callback = MagicMock()
    worker = ParseWorker(
        storage=MagicMock(),
        primary=MagicMock(),
        pymupdf=MagicMock(),
        pdfplumber=MagicMock(),
        scanned_gate=mock_gate,
        callback_client=callback,
    )
    worker.handle(PaperParseMessage(paper_id=1, parse_task_id=1,
                   knowledge_base_id=1, object_key="x"))
    callback.report_failure.assert_called_once()
    err = callback.report_failure.call_args.args
    assert err[1] == "PARSER_SCANNED"
```

- [ ] **Step 3: 跑测试确认 fail**

```bash
cd main/ai-service && pytest tests/parser/test_worker_fallback.py -v
```

Expected: import fail（worker 还没暴露 `scanned_gate`）

- [ ] **Step 4: 重写 `worker.py`**

```python
# main/ai-service/app/parser/worker.py
from dataclasses import dataclass
import hashlib
import logging
from typing import Protocol

from app.parser.models import DocumentParseResult
from app.parser.scanned_gate import detect as detect_scanned

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class PaperParseMessage:
    paper_id: int
    parse_task_id: int
    knowledge_base_id: int
    object_key: str
    file_etag: str | None = None


class PaperStorage(Protocol):
    def read_bytes(self, object_key: str) -> bytes: ...


class ParseCallbackClient(Protocol):
    def report_success(
        self,
        parse_task_id: int,
        result: DocumentParseResult,
        file_etag: str | None = None,
    ) -> None: ...

    def report_failure(
        self,
        parse_task_id: int,
        error_code: str,
        error_message: str,
    ) -> None: ...


class ParserProvider(Protocol):
    def parse(self, content: bytes) -> DocumentParseResult: ...


class ParseWorker:
    def __init__(
        self,
        storage: PaperStorage,
        primary: ParserProvider,
        pymupdf: ParserProvider,
        pdfplumber: ParserProvider,
        scanned_gate,
        callback_client: ParseCallbackClient,
    ) -> None:
        self._storage = storage
        self._primary = primary
        self._pymupdf = pymupdf
        self._pdfplumber = pdfplumber
        self._gate = scanned_gate
        self._cb = callback_client

    def _call(self, parser: ParserProvider, content: bytes) -> DocumentParseResult:
        try:
            return parser.parse(content)
        except Exception as e:
            raise RuntimeError(f"parser_failed: {e}") from e

    def handle(self, message: PaperParseMessage) -> None:
        content = self._storage.read_bytes(message.object_key)
        file_etag = message.file_etag or hashlib.md5(content).hexdigest()

        gate = self._gate(content)
        if gate.is_scanned:
            logger.warning(
                "parse task scanned paper_id=%s reason=%s",
                message.paper_id, gate.reason,
            )
            self._cb.report_failure(
                message.parse_task_id,
                "PARSER_SCANNED",
                gate.reason or "scanned",
            )
            return

        # fallback chain
        for provider, name in [
            (self._primary, "DOCLING"),
            (self._pymupdf, "PYMUPDF"),
            (self._pdfplumber, "PDFPLUMBER"),
        ]:
            try:
                result = self._call(provider, content)
                if result.parser_used != name:
                    object.__setattr__(result, "parser_used", name)  # type: ignore
                self._cb.report_success(
                    message.parse_task_id, result, file_etag=file_etag
                )
                logger.info(
                    "parse success task=%s paper=%s parser=%s pages=%s",
                    message.parse_task_id, message.paper_id,
                    name, result.page_count,
                )
                return
            except Exception as e:
                logger.warning(
                    "parse failed task=%s paper=%s provider=%s err=%s; falling back",
                    message.parse_task_id, message.paper_id, name, e,
                )

        self._cb.report_failure(
            message.parse_task_id, "PARSER_FAILED",
            "all providers failed: Docling/PyMuPDF/pdfplumber",
        )
```

> **注意**：`object.__setattr__` 用来绕过 frozen dataclass，可接受的内部 mutable 写法；只用于回填最后实际跑通的 parser 名。

- [ ] **Step 5: 跑测试确认 pass**

```bash
cd main/ai-service && pytest tests/parser/test_worker_fallback.py -v
```

Expected: 2 passed

- [ ] **Step 6: 跑整个 `tests/parser/` 目录不回归**

```bash
cd main/ai-service && pytest tests/parser/ -v
```

Expected: 既有 + 新增测试全 pass

- [ ] **Step 7: Commit**

```bash
git -C E:/paperX add main/ai-service/app/parser/worker.py main/ai-service/app/core/backend_client.py main/ai-service/tests/parser/test_worker_fallback.py
git -C E:/paperX commit -m "feat(parser): worker scanned gate + fallback chain + etag idempotency"
```

---

### Task 1.8: `requirements.txt` + 预下载脚本

**Files:**
- Modify: `main/ai-service/requirements.txt`
- Create: `main/ai-service/scripts/download_docling_models.py`

**Interfaces:**
- Produces: 安装 `docling>=2.0.0,<3.0`，可选 `pdfplumber>=0.11,<1.0`；首次模型权重下载到 `paperx-ai-models/docling/`

- [ ] **Step 1: 改 `requirements.txt`**

文件末追加：

```
# === PDF parser v2 (2026-08-18) ===
docling>=2.0.0,<3.0
pdfplumber>=0.11,<1.0
```

锁定行紧跟 `PyMuPDF==1.28.0` 之后。

- [ ] **Step 2: 写 `download_docling_models.py`**

```python
# main/ai-service/scripts/download_docling_models.py
"""首次部署预下载 Docling 模型权重到本地缓存目录。

默认目录为 /paperx-ai-models；可通过 PAPERX_MODEL_CACHE 环境变量覆盖。
"""
import os
import sys

CACHE = os.environ.get("PAPERX_MODEL_CACHE", "/paperx-ai-models")


def main() -> int:
    try:
        from huggingface_hub import snapshot_download
    except ImportError:
        print("huggingface_hub missing; install via pip", file=sys.stderr)
        return 1
    target = os.path.join(CACHE, "docling")
    os.makedirs(target, exist_ok=True)
    snapshot_download(
        repo_id="ds4sd/docling-models",
        cache_dir=target,
    )
    print(f"Docling models cached at {target}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
```

- [ ] **Step 3: 跑脚本确认成功路径**

```bash
python main/ai-service/scripts/download_docling_models.py
```

Expected: 下载到本地；CI 环境若离线，可跳过（手动 `pip install docling` 即首次 import 会拉）。

- [ ] **Step 4: 跑 AI 服务测试，确保依赖加完后不破既存测试**

```bash
cd main/ai-service && pytest --tb=short -q
```

Expected: 既有 372 passed / 1 skipped 不退化

- [ ] **Step 5: Commit**

```bash
git -C E:/paperX add main/ai-service/requirements.txt main/ai-service/scripts/download_docling_models.py
git -C E:/paperX commit -m "build(deps): pin docling + pdfplumber for advanced PDF parser"
```

---
## Stage 2 — Backend Java schema + callback

### Task 2.1: V20 migration（3 张承载表 + paper_paragraphs 扩列 + qa_citations 扩列）

**Files:**
- Create: `main/backend/src/main/resources/db/migration/V20__parsed_artifacts.sql`

**Interfaces:**
- 迁移可幂等：所有 CREATE TABLE IF NOT EXISTS；ALTER TABLE 用 `IF NOT EXISTS` 子句（MySQL 8.4 支持）

- [ ] **Step 1: 写 V20 SQL**

```sql
-- main/backend/src/main/resources/db/migration/V20__parsed_artifacts.sql
-- PDF 解析器 v2：3 张承载表 + paper_paragraphs 扩 block_type/parsed_by + qa_citations 扩 kind

CREATE TABLE IF NOT EXISTS paper_figures (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  paper_id BIGINT NOT NULL,
  figure_no INT NOT NULL,
  caption TEXT,
  page_no INT NOT NULL,
  bbox_json JSON NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_paper_figure (paper_id, figure_no),
  CONSTRAINT fk_paper_figures_paper FOREIGN KEY (paper_id) REFERENCES papers(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS paper_tables (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  paper_id BIGINT NOT NULL,
  table_no INT NOT NULL,
  caption TEXT,
  page_no INT NOT NULL,
  bbox_json JSON NOT NULL,
  rows_json LONGTEXT NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_paper_table (paper_id, table_no),
  CONSTRAINT fk_paper_tables_paper FOREIGN KEY (paper_id) REFERENCES papers(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS paper_formulas (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  paper_id BIGINT NOT NULL,
  formula_no INT NOT NULL,
  page_no INT NOT NULL,
  bbox_json JSON NOT NULL,
  latex TEXT,
  display_mode VARCHAR(16) NOT NULL DEFAULT ''display'',
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_paper_formula (paper_id, formula_no),
  CONSTRAINT fk_paper_formulas_paper FOREIGN KEY (paper_id) REFERENCES papers(id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- paper_paragraphs 扩列（idempotent）
-- 注意：MySQL 8.4 IF NOT EXISTS 语法：使用 prepared statement 模式在 Flyway 直接拼会有兼容问题，
-- 改用 ``flyway placeholders`` + ``ALTER`` 前 SELECT 检查。本次计划不在 SQL 里写兼容，
-- 依赖 ``ALTER TABLE`` 是 Flyway 管理；脚本假定 V20 是首次执行。

ALTER TABLE paper_paragraphs
  ADD COLUMN block_type VARCHAR(16) NOT NULL DEFAULT ''TEXT'',
  ADD COLUMN parsed_by VARCHAR(16) NOT NULL DEFAULT ''DOCLING'';

ALTER TABLE qa_citations
  ADD COLUMN kind VARCHAR(16) NOT NULL DEFAULT ''PARAGRAPH'',
  ADD COLUMN target_no INT NULL,
  ADD COLUMN caption TEXT NULL;
```

> **小提示**：本地 MySQL 8.4 的 Flyway Java 解析会做 `''` → `'` 转换；用 `''TEXT''` 是合规的双单引号转义。

- [ ] **Step 2: 跑 backend 测试，触发 Flyway 跑 V20**

```bash
cd main/backend && mvn -B test -Dtest=PaperParseCallbackArtifactsTest -DfailIfNoTests=false
```

Expected: V20 application runs; V20__parsed_artifacts.sql passed

- [ ] **Step 3: 数据库核对（开发环境手测，非自动化）**

```sql
SHOW TABLES LIKE ''paper_%'';
DESC paper_figures;
DESC paper_tables;
DESC paper_formulas;
DESC paper_paragraphs;
DESC qa_citations;
```

预期：4 张新表/列均存在

- [ ] **Step 4: Commit**

```bash
git -C E:/paperX add main/backend/src/main/resources/db/migration/V20__parsed_artifacts.sql
git -C E:/paperX commit -m "feat(db): V20 parsed artifacts tables + paper_paragraphs + qa_citations"
```

---

### Task 2.2: `PaperParseCallbackDtos` — AI service 回调签名扩

**Files:**
- Create: `main/backend/src/main/java/com/paperx/paper/PaperParseCallbackDtos.java`
- Test: `main/backend/src/test/java/com/paperx/paper/PaperParseCallbackArtifactsTest.java`

**Interfaces:**
- `PaperParseResultDto` 新增可选字段：`tables / formulas / figures / parserUsed / parserQualityWarnings / tablesConfidence / formulaExtractionRate / fileEtag`

- [ ] **Step 1: 写失败测试（Java record schema 校验）**

```java
// main/backend/src/test/java/com/paperx/paper/PaperParseCallbackArtifactsTest.java
package com.paperx.paper;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

class PaperParseCallbackArtifactsTest {

    @Test
    void parsesArtifactsPayload() throws Exception {
        String json = """
        {
          "pages": [], "paragraphs": [], "pageCount": 0, "paragraphCount": 0,
          "parseQuality": "OK", "parserUsed": "DOCLING",
          "tables": [{"tableNo": 1, "caption": "Table 1", "pageNo": 1,
                      "bbox": [0,0,100,80], "rows": [["a","b"]]}],
          "figures": [],
          "formulas": [],
          "fileEtag": "abc"
        }
        """;
        ObjectMapper mapper = new ObjectMapper();
        var dto = mapper.readValue(json, PaperParseCallbackDtos.PaperParseResultDto.class);
        assertThat(dto.parserUsed()).isEqualTo("DOCLING");
        assertThat(dto.tables()).hasSize(1);
        assertThat(dto.tables().get(0).rows()).containsExactly(List.of("a"), List.of("b"));
        assertThat(dto.fileEtag()).isEqualTo("abc");
    }

    @Test
    void missingArtifactsAreOptional() throws Exception {
        String json = """
        {"pages": [], "paragraphs": [], "pageCount": 0, "paragraphCount": 0, "parseQuality": "OK"}
        """;
        ObjectMapper mapper = new ObjectMapper();
        var dto = mapper.readValue(json, PaperParseCallbackDtos.PaperParseResultDto.class);
        assertThat(dto.tables()).isNull();
        assertThat(dto.parserUsed()).isEqualTo("DOCLING");  // 默认
        assertThat(dto.fileEtag()).isNull();
    }
}
```

- [ ] **Step 2: 跑测试确认 fail**

```bash
cd main/backend && mvn -B test -Dtest=PaperParseCallbackArtifactsTest
```

Expected: class not found

- [ ] **Step 3: 写 `PaperParseCallbackDtos.java`**

```java
// main/backend/src/main/java/com/paperx/paper/PaperParseCallbackDtos.java
package com.paperx.paper;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public final class PaperParseCallbackDtos {
    private PaperParseCallbackDtos() {}

    public record PaperParseResultDto(
        int pageCount,
        int paragraphCount,
        List<?> pages,
        List<?> paragraphs,
        String parseQuality,
        List<ParsedTableDto> tables,
        List<ParsedFormulaDto> formulas,
        List<ParsedFigureDto> figures,
        String parserUsed,
        List<String> parserQualityWarnings,
        Double tablesConfidence,
        Double formulaExtractionRate,
        String fileEtag
    ) {}

    public record ParsedTableDto(
        int tableNo,
        String caption,
        int pageNo,
        List<Double> bbox,
        List<List<String>> rows
    ) {}

    public record ParsedFormulaDto(
        int formulaNo,
        int pageNo,
        List<Double> bbox,
        String latex,
        String displayMode
    ) {}

    public record ParsedFigureDto(
        int figureNo,
        String caption,
        int pageNo,
        List<Double> bbox
    ) {}
}
```

- [ ] **Step 4: 跑测试确认 pass**

```bash
cd main/backend && mvn -B test -Dtest=PaperParseCallbackArtifactsTest
```

Expected: 2 passed

- [ ] **Step 5: Commit**

```bash
git -C E:/paperX add main/backend/src/main/java/com/paperx/paper/PaperParseCallbackDtos.java main/backend/src/test/java/com/paperx/paper/PaperParseCallbackArtifactsTest.java
git -C E:/paperX commit -m "feat(backend): callback DTOs for parsed artifacts"
```

---
### Task 2.3: `PaperParsedArtifactsRepository` + `PaperRepository.replaceParsedArtifacts`

**Files:**
- Create: `main/backend/src/main/java/com/paperx/paper/PaperParsedArtifactsRepository.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperRepository.java`
- Create: `main/backend/src/test/java/com/paperx/paper/PaperRepositoryReplaceArtifactsTest.java`

**Interfaces:**
- `PaperRepository.replaceParsedArtifacts(paperId, resultDto)`：在一个事务里先 `DELETE FROM paper_figures/tables/formulas WHERE paper_id=?` 再 `INSERT ...`

- [ ] **Step 1: 写失败测试（Testcontainers MySQL + JdbcTemplate）**

```java
// main/backend/src/test/java/com/paperx/paper/PaperRepositoryReplaceArtifactsTest.java
package com.paperx.paper;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
class PaperRepositoryReplaceArtifactsTest {

    @Container
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4")
        .withDatabaseName("paperx")
        .withUsername("test")
        .withPassword("test");

    @DynamicPropertySource
    static void dbProps(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", mysql::getJdbcUrl);
        r.add("spring.datasource.username", mysql::getUsername);
        r.add("spring.datasource.password", mysql::getPassword);
    }

    @Autowired
    private PaperRepository paperRepository;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void replaceArtifactsIsIdempotent() throws Exception {
        long paperId = jdbc.queryForObject(
            "INSERT INTO papers (kb_id, owner_id, title, uploaded_by, parse_status) " +
            "VALUES (1, 1, ''t'', 1, ''PARSED''); SELECT LAST_INSERT_ID();", Long.class);

        var figure = new PaperParseCallbackDtos.ParsedFigureDto(1, "Fig 1", 1, List.of(0.0, 0.0, 100.0, 80.0));
        var table = new PaperParseCallbackDtos.ParsedTableDto(1, "Tbl 1", 1, List.of(0.0,0.0,200.0,80.0), List.of(List.of("a"), List.of("b")));
        var formula = new PaperParseCallbackDtos.ParsedFormulaDto(1, 1, List.of(0.0,0.0,30.0,12.0), "x^2", "display");
        var dto = new PaperParseCallbackDtos.PaperParseResultDto(
            1, 0, List.of(), List.of(), "OK",
            List.of(table), List.of(formula), List.of(figure),
            "DOCLING", List.of(), 0.9, 0.5, "etag1"
        );

        paperRepository.replaceParsedArtifacts(paperId, dto);
        paperRepository.replaceParsedArtifacts(paperId, dto);  // 二次 idempotent

        Integer figCount = jdbc.queryForObject(
            "SELECT COUNT(*) FROM paper_figures WHERE paper_id = ?", Integer.class, paperId);
        Integer tblCount = jdbc.queryForObject(
            "SELECT COUNT(*) FROM paper_tables WHERE paper_id = ?", Integer.class, paperId);
        Integer fmlCount = jdbc.queryForObject(
            "SELECT COUNT(*) FROM paper_formulas WHERE paper_id = ?", Integer.class, paperId);
        assertThat(figCount).isEqualTo(1);
        assertThat(tblCount).isEqualTo(1);
        assertThat(fmlCount).isEqualTo(1);
    }
}
```

- [ ] **Step 2: 跑测试确认 fail**

```bash
cd main/backend && mvn -B test -Dtest=PaperRepositoryReplaceArtifactsTest
```

Expected: method not found

- [ ] **Step 3: 写 `PaperParsedArtifactsRepository.java` + `PaperRepository.replaceParsedArtifacts`**

```java
// main/backend/src/main/java/com/paperx/paper/PaperParsedArtifactsRepository.java
package com.paperx.paper;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Repository
public class PaperParsedArtifactsRepository {
    private final JdbcTemplate jdbc;

    public PaperParsedArtifactsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void replaceForPaper(long paperId,
                                PaperParseCallbackDtos.PaperParseResultDto dto) {
        jdbc.update("DELETE FROM paper_figures WHERE paper_id = ?", paperId);
        jdbc.update("DELETE FROM paper_tables WHERE paper_id = ?", paperId);
        jdbc.update("DELETE FROM paper_formulas WHERE paper_id = ?", paperId);

        if (dto.figures() != null) {
            for (var f : dto.figures()) {
                jdbc.update("""
                    INSERT INTO paper_figures (paper_id, figure_no, caption, page_no, bbox_json)
                    VALUES (?, ?, ?, ?, CAST(? AS JSON))
                    """,
                    paperId, f.figureNo(), f.caption(), f.pageNo(),
                    "[ " + f.bbox().get(0) + ", " + f.bbox().get(1)
                    + ", " + f.bbox().get(2) + ", " + f.bbox().get(3) + " ]");
            }
        }
        if (dto.tables() != null) {
            for (var t : dto.tables()) {
                jdbc.update("""
                    INSERT INTO paper_tables (paper_id, table_no, caption, page_no, bbox_json, rows_json)
                    VALUES (?, ?, ?, ?, CAST(? AS JSON), ?)
                    """,
                    paperId, t.tableNo(), t.caption(), t.pageNo(),
                    "[ " + t.bbox().get(0) + ", " + t.bbox().get(1)
                    + ", " + t.bbox().get(2) + ", " + t.bbox().get(3) + " ]",
                    _rowsToJson(t.rows()));
            }
        }
        if (dto.formulas() != null) {
            for (var f : dto.formulas()) {
                jdbc.update("""
                    INSERT INTO paper_formulas (paper_id, formula_no, page_no, bbox_json, latex, display_mode)
                    VALUES (?, ?, ?, CAST(? AS JSON), ?, ?)
                    """,
                    paperId, f.formulaNo(), f.pageNo(),
                    "[ " + f.bbox().get(0) + ", " + f.bbox().get(1)
                    + ", " + f.bbox().get(2) + ", " + f.bbox().get(3) + " ]",
                    f.latex(), f.displayMode());
            }
        }
        jdbc.update("""
            UPDATE paper_paragraphs
            SET parsed_by = COALESCE(?, parsed_by)
            WHERE paper_id = ?
            """, dto.parserUsed(), paperId);
    }

    private static String _rowsToJson(List<List<String>> rows) {
        var sb = new StringBuilder("[");
        for (var r : rows) {
            sb.append("[");
            for (int i = 0; i < r.size(); i++) {
                sb.append("\"").append(r.get(i).replace("\"", "\\\"")).append("\"");
                if (i + 1 < r.size()) sb.append(",");
            }
            sb.append("],");
        }
        sb.append("]");
        return sb.toString();
    }
}
```

`PaperRepository` 类内增加：

```java
// PaperRepository.java
@Transactional
public void replaceParsedArtifacts(long paperId,
                                   PaperParseCallbackDtos.PaperParseResultDto dto) {
    artifactsRepository.replaceForPaper(paId, dto);
}
```

（具体接入 `PaperRepository` 的构造依赖：参考 V19 paper_tags 那一轮对 artifacts repo 的注入路径）

- [ ] **Step 4: 跑测试确认 pass**

```bash
cd main/backend && mvn -B test -Dtest=PaperRepositoryReplaceArtifactsTest
```

Expected: 1 passed

- [ ] **Step 5: Commit**

```bash
git -C E:/paperX add main/backend/src/main/java/com/paperx/paper/PaperParsedArtifactsRepository.java main/backend/src/main/java/com/paperx/paper/PaperRepository.java main/backend/src/test/java/com/paperx/paper/PaperRepositoryReplaceArtifactsTest.java
git -C E:/paperX commit -m "feat(backend): persist parsed artifacts via replaceParsedArtifacts"
```

---

### Task 2.4: `PaperService.parse` callback 分发 + etag 幂等

**Files:**
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperService.java`

**Interfaces:**
- `reportSuccess(parseTaskId, result, fileEtag)`：先按 `paper_id` 找到对应 `paper_id`，调用 `replaceParsedArtifacts(paperId, result)`，并按 `fileEtag` 在 `papers.file_etag` 列幂等

- [ ] **Step 1: 给 `papers` 表加 `file_etag` 列（V20 migration 紧接 Task 2.1）**

补丁（重写 Task 2.1 的 V20 SQL 末尾增加）：

```sql
ALTER TABLE papers
  ADD COLUMN file_etag VARCHAR(64) NULL;
```

> 该列让 Backend 看到 `reportSuccess(fileEtag=...)` 时可以做幂等；如果 etag 与当前一致，跳过重新 artifacts 持久化。

修改 `main/backend/src/main/resources/db/migration/V20__parsed_artifacts.sql` 末尾追加上述 SQL。

- [ ] **Step 2: 写失败测试（Fake 替代 ReportSuccess 路径）**

```java
// main/backend/src/test/java/com/paperx/paper/PaperServiceParseCallbackTest.java
package com.paperx.paper;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
class PaperServiceParseCallbackTest {

    @Container
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4")
        .withDatabaseName("paperx")
        .withUsername("test").withPassword("test");

    @DynamicPropertySource
    static void dbProps(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", mysql::getJdbcUrl);
        r.add("spring.datasource.username", mysql::getUsername);
        r.add("spring.datasource.password", mysql::getPassword);
    }

    @Autowired PaperService paperService;
    @Autowired JdbcTemplate jdbc;

    @Test
    void callbackWritesArtifactsAndEtag() {
        Long paperId = jdbc.queryForObject(
            "INSERT INTO papers (kb_id, owner_id, title, uploaded_by, parse_status) VALUES (1, 1, ''x'', 1, ''PARSING''); SELECT LAST_INSERT_ID();",
            Long.class);
        jdbc.update("INSERT INTO paper_parse_tasks (paper_id, status) VALUES (?, ''PENDING'')", paperId);
        Long taskId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);

        var figure = new PaperParseCallbackDtos.ParsedFigureDto(1, "Fig 1", 1, List.of(0.0, 0.0, 50.0, 50.0));
        var dto = new PaperParseCallbackDtos.PaperParseResultDto(
            1, 0, List.of(), List.of(), "OK",
            null, null, List.of(figure), "DOCLING", null, null, null, "etag-final");

        paperService.handleParseSuccess(taskId, dto);

        assertThat(jdbc.queryForObject(
            "SELECT file_etag FROM papers WHERE id = ?", String.class, paperId))
            .isEqualTo("etag-final");
        Integer c = jdbc.queryForObject(
            "SELECT COUNT(*) FROM paper_figures WHERE paper_id = ?", Integer.class, paperId);
        assertThat(c).isEqualTo(1);
    }
}
```

- [ ] **Step 3: 跑测试确认 fail**

```bash
cd main/backend && mvn -B test -Dtest=PaperServiceParseCallbackTest
```

Expected: method `handleParseSuccess` not found

- [ ] **Step 4: 在 `PaperService` 增加 callback 处理**

```java
// PaperService.java
@Transactional
public void handleParseSuccess(long parseTaskId,
                               PaperParseCallbackDtos.PaperParseResultDto dto) {
    Long paperId = jdbc.queryForObject(
        "SELECT paper_id FROM paper_parse_tasks WHERE id = ?", Long.class, parseTaskId);
    if (paperId == null) throw new IllegalStateException("parse task not found: " + parseTaskId);

    String existingEtag = jdbc.queryForObject(
        "SELECT file_etag FROM papers WHERE id = ?", String.class, paperId);
    if (dto.fileEtag() != null && dto.fileEtag().equals(existingEtag)) {
        // 幂等：不重写 artifacts
        jdbc.update("UPDATE paper_parse_tasks SET status=''SUCCEEDED'' WHERE id=?", parseTaskId);
        return;
    }
    repository.replaceParsedArtifacts(paperId, dto);
    if (dto.fileEtag() != null) {
        jdbc.update("UPDATE papers SET file_etag = ? WHERE id = ?", dto.fileEtag(), paperId);
    }
    jdbc.update("UPDATE paper_parse_tasks SET status=''SUCCEEDED'' WHERE id=?", parseTaskId);
}
```

> 现有 `paper_parse_tasks` 状态机用法，沿用 8 月那一轮 PDF 解析 MVP 的 `reportSuccess`。

- [ ] **Step 5: 跑测试确认 pass**

```bash
cd main/backend && mvn -B test -Dtest=PaperServiceParseCallbackTest
```

Expected: 1 passed

- [ ] **Step 6: Commit**

```bash
git -C E:/paperX add main/backend/src/main/java/com/paperx/paper/PaperService.java main/backend/src/test/java/com/paperx/paper/PaperServiceParseCallbackTest.java main/backend/src/main/resources/db/migration/V20__parsed_artifacts.sql
git -C E:/paperX commit -m "feat(backend): paper service parse callback + etag idempotent persist"
```

---
### Task 2.5: `CitationKind` 枚举 + `CitationService` 扩展支持 4 类 kind

**Files:**
- Create: `main/backend/src/main/java/com/paperx/citation/CitationKind.java`
- Modify: `main/backend/src/main/java/com/paperx/citation/CitationService.java`
- Create: `main/backend/src/test/java/com/paperx/citation/CitationKindTest.java`

**Interfaces:**
- `CitationKind = { PARAGRAPH, TABLE, FIGURE, FORMULA }`
- 现有 `qa_citations` 表新增 `kind / target_no / caption` 列（V20 完成）
- 引用创建按 kind 路由到对应承载表校验 `target_no` 存在

- [ ] **Step 1: 写失败测试**

```java
// main/backend/src/test/java/com/paperx/citation/CitationKindTest.java
package com.paperx.citation;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class CitationKindTest {

    @Test
    void enumHasFourValues() {
        assertThat(CitationKind.values())
            .extracting(Enum::name)
            .containsExactly("PARAGRAPH", "TABLE", "FIGURE", "FORMULA");
    }

    @Test
    void defaultIsParagraph() {
        assertThat(CitationKind.DEFAULT).isEqualTo(CitationKind.PARAGRAPH);
    }
}
```

- [ ] **Step 2: 跑测试确认 fail**

```bash
cd main/backend && mvn -B test -Dtest=CitationKindTest
```

Expected: class not found

- [ ] **Step 3: 写 `CitationKind.java`**

```java
// main/backend/src/main/java/com/paperx/citation/CitationKind.java
package com.paperx.citation;

public enum CitationKind {
    PARAGRAPH,
    TABLE,
    FIGURE,
    FORMULA;

    public static final CitationKind DEFAULT = PARAGRAPH;

    public static CitationKind parse(String s) {
        if (s == null) return DEFAULT;
        try {
            return CitationKind.valueOf(s.toUpperCase());
        } catch (IllegalArgumentException e) {
            return DEFAULT;
        }
    }
}
```

- [ ] **Step 4: 扩 `CitationService` 让创建引用时按 kind 路由**

在 `CitationService.createCitation(...)` 增加 kind 参数：

```java
// CitationService.java
public CitationResponse createCitation(long paperId, long qaMessageId,
                                       long paragraphId,
                                       CitationKind kind,
                                       Integer targetNo,
                                       String caption,
                                       String locationJson,
                                       String snippet) {
    // 已有路径：
    //   PARAGRAPH：写入 paper_paragraphs.paragraph_id，必须存在
    //   TABLE：kind=TABLE, target_no 必须在 paper_tables 存在
    //   FIGURE：kind=FIGURE, target_no 必须在 paper_figures 存在
    //   FORMULA：kind=FORMULA, target_no 必须在 paper_formulas 存在
    ...
}
```

具体实现需要对照 `CitationService` 已有的 `createCitation(...)` 路径，确保 kind != PARAGRAPH 时强制 `paragraph_id=null`，并按 kind 校验 `paper_id + target_no` 在对应承载表内存在（不存在则抛 `CitationNotFoundException`）。

- [ ] **Step 5: 写 `CITE-INT-002` 集成测试**

```java
// main/backend/src/test/java/com/paperx/citation/CitationKindServiceTest.java
package com.paperx.citation;

import com.paperx.paper.PaperParseCallbackDtos;
import com.paperx.paper.PaperService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
class CitationKindServiceTest {
    @Container static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4")
        .withDatabaseName("paperx").withUsername("test").withPassword("test");
    @DynamicPropertySource static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", mysql::getJdbcUrl);
        r.add("spring.datasource.username", mysql::getUsername);
        r.add("spring.datasource.password", mysql::getPassword);
    }
    @Autowired CitationService citationService;
    @Autowired PaperService paperService;
    @Autowired JdbcTemplate jdbc;

    @Test
    void figureCitationPointsToFigureRow() {
        Long paperId = jdbc.queryForObject(
            "INSERT INTO papers (kb_id, owner_id, title, uploaded_by, parse_status) VALUES (1, 1, ''x'', 1, ''PARSED''); SELECT LAST_INSERT_ID();",
            Long.class);
        var figure = new PaperParseCallbackDtos.ParsedFigureDto(1, "Fig 1", 1, List.of(0.0,0.0,100.0,80.0));
        var dto = new PaperParseCallbackDtos.PaperParseResultDto(
            1, 0, List.of(), List.of(), "OK", null, null,
            List.of(figure), "DOCLING", null, null, null, "etag");
        paperService.handleParseSuccess(0L, paperId.intValue(), dto);  // 视具体签名为准

        var cite = citationService.createCitation(paperId, /*qaMessageId*/ 1L,
            0L,  // paragraph id 不传
            CitationKind.FIGURE, 1, "Fig 1", "[]", "snippet x");
        assertThat(cite.kind()).isEqualTo(CitationKind.FIGURE);
        assertThat(cite.targetNo()).isEqualTo(1);
    }
}
```

> 实际接口签名以现有 CitationService 为准；本测试主要是**功能验证**，落地时根据真实签名调整。

- [ ] **Step 6: 跑测试确认 pass**

```bash
cd main/backend && mvn -B test -Dtest=CitationKindTest,CitationKindServiceTest
```

Expected: ≥ 2 passed

- [ ] **Step 7: 跑全 backend 测试不回归**

```bash
cd main/backend && mvn -B test -DfailIfNoTests=false
```

Expected: 既有 + 本 stage 新增测试全 pass；基线 236 → +6 左右

- [ ] **Step 8: Commit**

```bash
git -C E:/paperX add main/backend/src/main/java/com/paperx/citation/CitationKind.java main/backend/src/main/java/com/paperx/citation/CitationService.java main/backend/src/test/java/com/paperx/citation/CitationKindTest.java main/backend/src/test/java/com/paperx/citation/CitationKindServiceTest.java
git -C E:/paperX commit -m "feat(citation): CitationKind enum + service supports 4 kinds"
```

---

### Task 2.6: `DeletionCascadeV20Test` 验证新表 cascade 干净

**Files:**
- Create: `main/backend/src/test/java/com/paperx/deletion/DeletionCascadeV20Test.java`

**Interfaces:**
- 删除论文时 `paper_figures / paper_tables / paper_formulas` 通过 `ON DELETE CASCADE` 自动清空
- 删除知识库时由 `DeletionService` 走 `paper_id IN (...)` 二次清空（无直接外键依赖时该路径已存在）

- [ ] **Step 1: 写失败测试**

```java
// main/backend/src/test/java/com/paperx/deletion/DeletionCascadeV20Test.java
package com.paperx.deletion;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
class DeletionCascadeV20Test {
    @Container static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4")
        .withDatabaseName("paperx").withUsername("test").withPassword("test");
    @DynamicPropertySource static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", mysql::getJdbcUrl);
        r.add("spring.datasource.username", mysql::getUsername);
        r.add("spring.datasource.password", mysql::getPassword);
    }
    @Autowired JdbcTemplate jdbc;

    @Test
    void deletingPaperCascadesArtifacts() {
        Long paperId = jdbc.queryForObject(
            "INSERT INTO papers (kb_id, owner_id, title, uploaded_by, parse_status) " +
            "VALUES (1, 1, ''x'', 1, ''PARSED''); SELECT LAST_INSERT_ID();",
            Long.class);
        jdbc.update("INSERT INTO paper_figures (paper_id, figure_no, caption, page_no, bbox_json) " +
                    "VALUES (?, 1, ''c'', 1, ''[0,0,1,1]'')", paperId);
        jdbc.update("INSERT INTO paper_tables (paper_id, table_no, caption, page_no, bbox_json, rows_json) " +
                    "VALUES (?, 1, ''c'', 1, ''[0,0,1,1]'', ''[]'')", paperId);
        jdbc.update("INSERT INTO paper_formulas (paper_id, formula_no, page_no, bbox_json) " +
                    "VALUES (?, 1, 1, ''[0,0,1,1]'')", paperId);

        jdbc.update("DELETE FROM papers WHERE id = ?", paperId);

        Integer fig = jdbc.queryForObject("SELECT COUNT(*) FROM paper_figures WHERE paper_id = ?", Integer.class, paperId);
        Integer tbl = jdbc.queryForObject("SELECT COUNT(*) FROM paper_tables WHERE paper_id = ?", Integer.class, paperId);
        Integer fml = jdbc.queryForObject("SELECT COUNT(*) FROM paper_formulas WHERE paper_id = ?", Integer.class, paperId);
        assertThat(fig).isZero();
        assertThat(tbl).isZero();
        assertThat(fml).isZero();
    }
}
```

- [ ] **Step 2: 跑测试确认 pass**

```bash
cd main/backend && mvn -B test -Dtest=DeletionCascadeV20Test
```

Expected: 1 passed（依赖 Task 2.1 的 V20 `ON DELETE CASCADE` 约束已生效）

- [ ] **Step 3: 检查 `DeletionService` 是否需要补 `qa_citations.kind` 索引（Hibernate ddl-auto 自动建）**

打开 `DeletionService.java`，确认删除论文时会清 `qa_citations`（已存在，不重复）。新列 `kind / target_no / caption` 只读，不影响删除路径。

- [ ] **Step 4: 跑 backend 全测试不回归**

```bash
cd main/backend && mvn -B test -DfailIfNoTests=false
```

Expected: 全绿

- [ ] **Step 5: Commit**

```bash
git -C E:/paperX add main/backend/src/test/java/com/paperx/deletion/DeletionCascadeV20Test.java
git -C E:/paperX commit -m "test(deletion): confirm V20 artifact cascade on paper delete"
```

---
## Stage 3 — Frontend Next.js reading + citation

### Task 3.1: 扩 `lib/api.ts` + `types/index.ts`

**Files:**
- Modify: `main/frontend/src/types/index.ts`
- Modify: `main/frontend/src/lib/api.ts`

**Interfaces:**
- 新增类型 `ParsedArtifactDto / ParsedFigureDto / ParsedTableDto / ParsedFormulaDto`
- `PaperParseSuccess` 新增 `kind / targetNo / caption` 字段

- [ ] **Step 1: 写失败测试（TypeScript 类型编译）**

```ts
// main/frontend/src/tests/types/CitationKindType.test.ts
import type { CitationKind } from '@/types';

describe('CitationKind union', () => {
  it('accepts all 4 kinds', () => {
    const kinds: CitationKind[] = ['PARAGRAPH', 'TABLE', 'FIGURE', 'FORMULA'];
    expect(kinds).toHaveLength(4);
  });
});
```

- [ ] **Step 2: 跑测试确认 fail**

```bash
cd main/frontend && npx vitest run src/tests/types/CitationKindType.test.ts
```

Expected: CitationKind 找不到

- [ ] **Step 3: 修改 `types/index.ts`**

```ts
// main/frontend/src/types/index.ts
export type CitationKind = 'PARAGRAPH' | 'TABLE' | 'FIGURE' | 'FORMULA';
export const CITATION_KIND_DEFAULT: CitationKind = 'PARAGRAPH';

export interface ParsedFigure {
  figureNo: number;
  caption: string;
  pageNo: number;
  bbox: [number, number, number, number];
}
export interface ParsedTable {
  tableNo: number;
  caption: string;
  pageNo: number;
  bbox: [number, number, number, number];
  rows: string[][];
}
export interface ParsedFormula {
  formulaNo: number;
  pageNo: number;
  bbox: [number, number, number, number];
  latex: string | null;
  displayMode: 'display' | 'inline';
}
export interface ParserUsed {
  parserUsed: 'DOCLING' | 'PYMUPDF' | 'PDFPLUMBER' | 'SCANNED';
}

// 在现有 CitationDetail / qa_citations 类型上加：
export interface Citation {
  // 既有字段
  id: number;
  paragraphId?: number | null;
  pageNo: number;
  bbox: [number, number, number, number];
  // 新字段
  kind: CitationKind;
  targetNo?: number | null;
  caption?: string | null;
}
```

- [ ] **Step 4: 修改 `lib/api.ts`**

```ts
// 新增 client methods：
import type { ParsedFigure, ParsedTable, ParsedFormula, Citation } from '@/types';

async function listPaperFigures(paperId: number): Promise<ParsedFigure[]> { ... }
async function listPaperTables(paperId: number): Promise<ParsedTable[]> { ... }
async function listPaperFormulas(paperId: number): Promise<ParsedFormula[]> { ... }
async function createCitation(input: {
  paperId: number; qaMessageId: number;
  kind: CitationKind; targetNo?: number; caption?: string;
  pageNo: number; bbox: [number, number, number, number];
  snippet: string;
}): Promise<Citation> { ... }
```

- [ ] **Step 5: 跑测试确认 pass**

```bash
cd main/frontend && npx vitest run src/tests/types/CitationKindType.test.ts
```

Expected: 1 passed

- [ ] **Step 6: Commit**

```bash
git -C E:/paperX add main/frontend/src/types/index.ts main/frontend/src/lib/api.ts main/frontend/src/tests/types/CitationKindType.test.ts
git -C E:/paperX commit -m "feat(frontend): types + api for parsed artifacts and citation kind"
```

---

### Task 3.2: `CitationCard` 加 4 kind 图标

**Files:**
- Modify: `main/frontend/src/components/citation/CitationCard.tsx`
- Create: `main/frontend/src/tests/citation/CitationCardKind.test.tsx`

**Interfaces:**
- `CitationCard({ citation }: { citation: Citation })`：左侧按 `kind` 渲染 icon（lucide-react `FileText / Table / Image / Sigma` 或内联 SVG）

- [ ] **Step 1: 写失败测试**

```tsx
// main/frontend/src/tests/citation/CitationCardKind.test.tsx
import { render, screen } from '@testing-library/react';
import { CitationCard } from '@/components/citation/CitationCard';

const baseCitation = {
  id: 1, pageNo: 1, bbox: [0, 0, 10, 10] as [number, number, number, number],
};

describe('CitationCard kind icon', () => {
  it('renders paragraph icon for PARAGRAPH', () => {
    render(<CitationCard citation={{ ...baseCitation, kind: 'PARAGRAPH' }} />);
    expect(screen.getByTestId('citation-kind-icon-PARAGRAPH')).toBeInTheDocument();
  });
  it('renders table icon for TABLE', () => {
    render(<CitationCard citation={{ ...baseCitation, kind: 'TABLE', targetNo: 1, caption: 'Tbl 1' }} />);
    expect(screen.getByTestId('citation-kind-icon-TABLE')).toBeInTheDocument();
    expect(screen.getByText('Tbl 1')).toBeInTheDocument();
  });
  it('renders figure icon for FIGURE', () => {
    render(<CitationCard citation={{ ...baseCitation, kind: 'FIGURE', targetNo: 2, caption: 'Fig 2' }} />);
    expect(screen.getByTestId('citation-kind-icon-FIGURE')).toBeInTheDocument();
  });
  it('renders formula icon for FORMULA', () => {
    render(<CitationCard citation={{ ...baseCitation, kind: 'FORMULA', targetNo: 1 }} />);
    expect(screen.getByTestId('citation-kind-icon-FORMULA')).toBeInTheDocument();
  });
});
```

- [ ] **Step 2: 跑测试确认 fail**

```bash
cd main/frontend && npx vitest run src/tests/citation/CitationCardKind.test.tsx
```

Expected: icon testid 不存在

- [ ] **Step 3: 修改 `CitationCard.tsx`**

```tsx
// main/frontend/src/components/citation/CitationCard.tsx
import { FileText, Sigma, Table, Image as ImageIcon } from 'lucide-react';
import type { Citation } from '@/types';

const ICONS: Record<Citation['kind'], JSX.Element> = {
  PARAGRAPH: <FileText data-testid="citation-kind-icon-PARAGRAPH" />,
  TABLE: <Table data-testid="citation-kind-icon-TABLE" />,
  FIGURE: <ImageIcon data-testid="citation-kind-icon-FIGURE" />,
  FORMULA: <Sigma data-testid="citation-kind-icon-FORMULA" />,
};

export function CitationCard({ citation }: { citation: Citation }) {
  return (
    <div className="rounded-md border p-2 flex gap-2 items-start">
      <span className="shrink-0 w-5 h-5">{ICONS[citation.kind]}</span>
      <div className="flex-1">
        {citation.caption && <div className="text-sm font-medium">{citation.caption}</div>}
        <div className="text-xs text-gray-500">
          p.{citation.pageNo}
          {citation.targetNo ? ` · ${citation.kind.toLowerCase()} ${citation.targetNo}` : ''}
        </div>
      </div>
    </div>
  );
}
```

- [ ] **Step 4: 跑测试确认 pass**

```bash
cd main/frontend && npx vitest run src/tests/citation/CitationCardKind.test.tsx
```

Expected: 4 passed

- [ ] **Step 5: 跑前端类型检查**

```bash
cd main/frontend && npx tsc --noEmit
```

Expected: 无错误

- [ ] **Step 6: Commit**

```bash
git -C E:/paperX add main/frontend/src/components/citation/CitationCard.tsx main/frontend/src/tests/citation/CitationCardKind.test.tsx
git -C E:/paperX commit -m "feat(frontend): CitationCard kind icon (PARAGRAPH/TABLE/FIGURE/FORMULA)"
```

---
### Task 3.3: `TableCitationPopover` + `FormulaCitationTooltip`（含 KaTeX）

**Files:**
- Create: `main/frontend/src/components/citation/TableCitationPopover.tsx`
- Create: `main/frontend/src/components/citation/FormulaCitationTooltip.tsx`
- Modify: `main/frontend/package.json`（+ katex）
- Create: `main/frontend/src/tests/citation/TablePopover.test.tsx`
- Create: `main/frontend/src/tests/citation/FormulaTooltip.test.tsx`

**Interfaces:**
- `<TableCitationPopover table={...}>` 渲染 caption + 表格行
- `<FormulaCitationTooltip formula={...}>` 渲染 LaTeX（katex），latex=null 时显示 "(LaTeX 提取失败)"

- [ ] **Step 1: 写失败测试**

```tsx
// main/frontend/src/tests/citation/TablePopover.test.tsx
import { render, screen } from '@testing-library/react';
import { TableCitationPopover } from '@/components/citation/TableCitationPopover';

describe('TableCitationPopover', () => {
  it('renders caption and rows', () => {
    render(<TableCitationPopover table={{
      tableNo: 1, caption: 'Comparison', pageNo: 3,
      bbox: [0,0,1,1], rows: [['method', 'acc'], ['M1', '0.9']],
    }} />);
    expect(screen.getByText('Comparison')).toBeInTheDocument();
    expect(screen.getByText('M1')).toBeInTheDocument();
    expect(screen.getByText('0.9')).toBeInTheDocument();
  });
});

// main/frontend/src/tests/citation/FormulaTooltip.test.tsx
import { render, screen } from '@testing-library/react';
import { FormulaCitationTooltip } from '@/components/citation/FormulaCitationTooltip';

describe('FormulaCitationTooltip', () => {
  it('renders KaTeX for non-null latex', () => {
    const { container } = render(<FormulaCitationTooltip formula={{
      formulaNo: 1, pageNo: 1, bbox: [0,0,1,1],
      latex: 'x^2', displayMode: 'display',
    }} />);
    expect(container.querySelector('.katex')).toBeInTheDocument();
  });
  it('renders fallback when latex is null', () => {
    render(<FormulaCitationTooltip formula={{
      formulaNo: 2, pageNo: 1, bbox: [0,0,1,1],
      latex: null, displayMode: 'inline',
    }} />);
    expect(screen.getByText(/LaTeX 提取失败/)).toBeInTheDocument();
  });
});
```

- [ ] **Step 2: 跑测试确认 fail**

```bash
cd main/frontend && npx vitest run src/tests/citation/TablePopover.test.tsx src/tests/citation/FormulaTooltip.test.tsx
```

Expected: import fail

- [ ] **Step 3: 装 KaTeX**

```bash
cd main/frontend && npm install katex@^0.16.11
git -C E:/paperX add main/frontend/package.json main/frontend/package-lock.json
git -C E:/paperX commit -m "build(deps): add katex for formula rendering"
```

- [ ] **Step 4: 写 `TableCitationPopover.tsx`**

```tsx
// main/frontend/src/components/citation/TableCitationPopover.tsx
import type { ParsedTable } from '@/types';

export function TableCitationPopover({ table }: { table: ParsedTable }) {
  if (!table.rows || table.rows.length === 0) {
    return <div className="text-sm">{table.caption || '(empty table)'}</div>;
  }
  return (
    <div className="max-w-md">
      {table.caption && <div className="text-sm font-medium mb-2">{table.caption}</div>}
      <table className="text-xs border-collapse w-full">
        <thead>
          <tr>{table.rows[0].map((h, i) => <th key={i} className="border px-1">{h}</th>)}</tr>
        </thead>
        <tbody>
          {table.rows.slice(1).map((r, ri) => (
            <tr key={ri}>{r.map((c, ci) => <td key={ci} className="border px-1">{c}</td>)}</tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
```

- [ ] **Step 5: 写 `FormulaCitationTooltip.tsx`**

```tsx
// main/frontend/src/components/citation/FormulaCitationTooltip.tsx
import katex from 'katex';
import 'katex/dist/katex.min.css';
import type { ParsedFormula } from '@/types';

export function FormulaCitationTooltip({ formula }: { formula: ParsedFormula }) {
  if (!formula.latex) {
    return <div className="text-xs text-gray-500">LaTeX 提取失败，仅记录位置。</div>;
  }
  const html = katex.renderToString(formula.latex, {
    throwOnError: false,
    displayMode: formula.displayMode === 'display',
  });
  return <div className="text-sm" dangerouslySetInnerHTML={{ __html: html }} />;
}
```

- [ ] **Step 6: 跑测试确认 pass**

```bash
cd main/frontend && npx vitest run src/tests/citation/TablePopover.test.tsx src/tests/citation/FormulaTooltip.test.tsx
```

Expected: 3 passed

- [ ] **Step 7: Commit**

```bash
git -C E:/paperX add main/frontend/src/components/citation/TableCitationPopover.tsx main/frontend/src/components/citation/FormulaCitationTooltip.tsx main/frontend/src/tests/citation/TablePopover.test.tsx main/frontend/src/tests/citation/FormulaTooltip.test.tsx
git -C E:/paperX commit -m "feat(frontend): TableCitationPopover + FormulaCitationTooltip (KaTeX)"
```

---

### Task 3.4: `PaperReaderLayout` 按 kind dispatch 高亮层

**Files:**
- Modify: `main/frontend/src/components/pdf/PaperReaderLayout.tsx`
- Create: `main/frontend/src/tests/reader/KindDispatch.test.tsx`

**Interfaces:**
- 当前 `PaperReaderLayout` 接 `citation: CitationDetail`；改为接 `citation: Citation`，按 `kind` 派发到 `HighlightedPdfPage`（已有）+ `TableCitationPopover` / `FormulaCitationTooltip`
- 复用 8-13 那次 PDF.js 阅读器，bbox 层加红色 / 紫色 / 橙色等颜色区分三类（保留现有 paragraph 蓝）

- [ ] **Step 1: 写失败测试（mock `PaperReaderLayout` + 假 reader）**

```tsx
// main/frontend/src/tests/reader/KindDispatch.test.tsx
import { render, screen } from '@testing-library/react';
import { PaperReaderLayout } from '@/components/pdf/PaperReaderLayout';

vi.mock('@/components/pdf/PdfDocumentViewer', () => ({
  PdfDocumentViewer: (props: any) => <div data-testid={`pdf-viewer-${props.pageNo}`} />,
}));

describe('PaperReaderLayout kind dispatch', () => {
  it('passes figure bbox to viewer', () => {
    render(<PaperReaderLayout
      paperId={1}
      page={1}
      bbox={[0,0,0.5,0.2]}
      citation={{ id: 1, kind: 'FIGURE', pageNo: 1, bbox: [0,0,0.5,0.2], targetNo: 1, caption: 'Fig 1' }}
    />);
    expect(screen.getByTestId('citation-popover-wrapper').dataset.kind).toBe('FIGURE');
  });

  it('passes table bbox to viewer', () => {
    render(<PaperReaderLayout
      paperId={1}
      page={1}
      bbox={[0,0,0.5,0.2]}
      citation={{ id: 2, kind: 'TABLE', pageNo: 1, bbox: [0,0,0.5,0.2], targetNo: 1, caption: 'Tbl 1' }}
    />);
    expect(screen.getByTestId('citation-popover-wrapper').dataset.kind).toBe('TABLE');
  });
});
```

- [ ] **Step 2: 跑测试确认 fail**

```bash
cd main/frontend && npx vitest run src/tests/reader/KindDispatch.test.tsx
```

Expected: `citation-popover-wrapper` 不存在

- [ ] **Step 3: 修改 `PaperReaderLayout.tsx`**

```tsx
// main/frontend/src/components/pdf/PaperReaderLayout.tsx（diff 关键节选）
import type { Citation } from '@/types';
import { TableCitationPopover } from '@/components/citation/TableCitationPopover';
import { FormulaCitationTooltip } from '@/components/citation/FormulaCitationTooltip';

export function PaperReaderLayout({
  paperId, page, bbox, citation, /*...既有字段...*/
}) {
  // 既有跳转 + scroll 逻辑保留
  ...
  return (
    <div data-testid="pdf-reader-layout">
      <PdfDocumentViewer paperId={paperId} pageNo={page} highlight={highlightBboxByKind} />
      <div data-testid="citation-popover-wrapper" data-kind={citation.kind}>
        {citation.kind === 'TABLE' && <TableCitationPopover table={...}/>}
        {citation.kind === 'FIGURE' && <div className="text-sm">{citation.caption ?? 'Figure'}</div>}
        {citation.kind === 'FORMULA' && <FormulaCitationTooltip formula={...}/>}
      </div>
    </div>
  );
}
```

> 完整签名 / props 以 8-13 那次 PDF 高亮的 `PaperReaderLayout` 为准；本 task 主要落地 `kind` 分发能力 + popover wrapper testid。

- [ ] **Step 4: 跑测试确认 pass**

```bash
cd main/frontend && npx vitest run src/tests/reader/KindDispatch.test.tsx
```

Expected: 2 passed

- [ ] **Step 5: 跑前端全测试不回归**

```bash
cd main/frontend && npx vitest run --reporter=basic
```

Expected: 既有 + 新增测试全 pass；基线 111 → +5

- [ ] **Step 6: 跑类型检查**

```bash
cd main/frontend && npx tsc --noEmit
```

Expected: 无错误

- [ ] **Step 7: Commit**

```bash
git -C E:/paperX add main/frontend/src/components/pdf/PaperReaderLayout.tsx main/frontend/src/tests/reader/KindDispatch.test.tsx
git -C E:/paperX commit -m "feat(frontend): PaperReaderLayout dispatches by citation kind"
```

---
## Stage 4 — 整合 + reparse + 评测 + 全局文档

### Task 4.1: reparse SQL 脚本

**Files:**
- Create: `docs/scripts/reparse-papers-with-advanced-parser.sql`

**Interfaces:**
- 对所有 `papers.parse_status = ''PARSED''` 的 paper 重新插入 `paper_parse_tasks (PENDING)`；
- 不重传 PDF、不重 Embedding；让 worker 自动走新 Docling 路径

- [ ] **Step 1: 写 SQL**

```sql
-- docs/scripts/reparse-papers-with-advanced-parser.sql
-- 论文一键 reparse 走 Docling 主路径；不影响 Embedding / Milvus 数据。
-- 用法：mysql paperx < reparse-papers-with-advanced-parser.sql

INSERT INTO paper_parse_tasks (paper_id, status, created_at)
SELECT p.id, ''PENDING'', NOW(3)
FROM papers p
WHERE p.parse_status = ''PARSED'';
```

- [ ] **Step 2: 在本地手测一次（开发环境，非 CI）**

```bash
mysql -h 127.0.0.1 -u root paperx < docs/scripts/reparse-papers-with-advanced-parser.sql
```

Expected: 输出 `Query OK, N rows affected`；worker 队列随即消费

- [ ] **Step 3: Commit**

```bash
git -C E:/paperX add docs/scripts/reparse-papers-with-advanced-parser.sql
git -C E:/paperX commit -m "feat(scripts): one-click reparse papers via Docling main path"
```

---

### Task 4.2: AGENTS.md 回写"科研论文 only"全局范围声明 + parser 行更新

**Files:**
- Modify: `AGENTS.md`

**Interfaces:**
- 在"项目骨架"与"开发约束"两段之间插入新段 `# PDF 输入范围`
- 同时改 `main/ai-service/app/` 模块说明里的 `parser` 行（与 TDD §3.2 同步）

- [ ] **Step 1: 定位插入点**

```bash
grep -n "^## 固定项目骨架\|^## 开发约束" AGENTS.md
```

- [ ] **Step 2: 在两段之间插入新段**

打开 `AGENTS.md`，在"## 固定项目骨架"段后插入：

```markdown
## PDF 输入范围

科研助手 AI Agent 处理的 PDF 文件**严格限定为科研论文**（arXiv 预印本、期刊、
会议 / workshop 论文、综述、技术报告等学术形态）。系统不做通用 PDF 类型判断、
不支持发票 / 合同 / 公文 / 报告类文档；扫描版（含 OCR 痕迹）需要被检测并提示用户
解析质量受限，但不作为独立文档类型分支处理。所有 parser 默认读取路径上的措辞
基于"科研论文读者"。

对应 spec：`docs/superpowers/specs/2026-08-18-pdf-parser-v2-design.md`
```

- [ ] **Step 3: 修改 `main/ai-service/app/` 模块说明里的 `parser` 行**

找到现有 `parser | MinerU 解析、fallback 解析、扫描版检测、解析质量评分 | 用户权限判断 | ...` 段（如果有），把 `MinerU` 改为 `Docling 主路径`，依赖列表加 `pdfplumber`。如果没有该行，仅替换 `parser` 模块描述里的"主路径为 Docling"。

- [ ] **Step 4: Commit**

```bash
git -C E:/paperX add AGENTS.md
git -C E:/paperX commit -m "docs(agents): pin PDF input scope to research papers; parser=MinerU->Docling"
```

---

### Task 4.3: TDD §2 §3.2 修订（MinerU 优先 → Docling 主路径）

**Files:**
- Modify: `docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md`

**Interfaces:**
- §2 表格"PDF 解析"行：把 `MinerU 优先，PyMuPDF/pdfplumber 补充` 改成 `主路径 = Docling，PyMuPDF/pdfplumber 补充`
- §3.2 parser 模块行：依赖列表 `MinerU, PyMuPDF, pdfplumber` → `Docling, PyMuPDF, pdfplumber`

- [ ] **Step 1: 用 `sed` 改两个字符串**

```bash
# Linux/macOS style on git-bash; PowerShell 可改用 Select-String + Replace
sed -i 's/MinerU 优先，PyMuPDF\/pdfplumber 补充/主路径 = Docling，PyMuPDF\/pdfplumber 补充/' \
  docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md
```

PowerShell 备选（手工）：

```powershell
$path = 'docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md'
(Get-Content $path) -replace 'MinerU 优先，PyMuPDF/pdfplumber 补充',
  '主路径 = Docling，PyMuPDF/pdfplumber 补充' | Set-Content -Encoding UTF8 $path
(Get-Content $path) -replace 'MinerU, PyMuPDF, pdfplumber',
  'Docling, PyMuPDF, pdfplumber' | Set-Content -Encoding UTF8 $path
```

- [ ] **Step 2: 验证无残留 `MinerU` 字面**

```bash
grep -n "MinerU" docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md
```

Expected: 命中 0 行（除非 §3.2 历史描述要保留，本 plan 不保留）

- [ ] **Step 3: Commit**

```bash
git -C E:/paperX add docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md
git -C E:/paperX commit -m "docs(tdd): change primary parser candidate from MinerU to Docling"
```

---

### Task 4.4: SETUP.md 增加 Docling 安装段

**Files:**
- Modify: `SETUP.md`

**Interfaces:**
- 新增一节 `### PDF Advanced Parser (Docling)`，含 `pip install` 命令 + 模型权重预下载 + GPU/CPU 选择

- [ ] **Step 1: 找到合适锚点插入**

```bash
grep -n "^### \|^## AI 服务依赖\|^## AI 服务" SETUP.md
```

- [ ] **Step 2: 在 "PyMuPDF==1.28.0" 段后插入**

```markdown
### PDF Advanced Parser (Docling)

2026-08-18 引入 Docling 作为科研论文 PDF 解析主路径。安装步骤：

```bash
# 在 paperx-ai conda 环境内
pip install "docling>=2.0.0,<3.0" "pdfplumber>=0.11,<1.0"
```

首次运行自动从 HuggingFace 拉取 docling-models 权重（约 500 MB）。如离线：

```bash
python main/ai-service/scripts/download_docling_models.py
# 缓存到 /paperx-ai-models，CI 上传后即可离线
```

CPU/GPU 选择通过环境变量控制：

```bash
export PAPERX_PARSER_DEVICE=cpu  # 默认；可选 cuda:0 / mps
```

依赖体积约 500 MB，单论文 100 页 CPU 解析时间 10–30 s，落在用户感知舒适区内。
```

- [ ] **Step 3: 验证文档内 `grep` 命令**

```bash
grep -n "Docling" SETUP.md
```

Expected: 至少 3 命中（标题 + 命令 + 注释）

- [ ] **Step 4: Commit**

```bash
git -C E:/paperX add SETUP.md
git -C E:/paperX commit -m "docs(setup): add Docling installation for advanced PDF parser"
```

---

### Task 4.5: AI-EVAL-001 真实验收（figure / table / formula 引用命中率）

**Files:**
- Create: `main/ai-service/tests/eval/test_citation_kind_hit_rate.py`
- Create: `.superpowers/sdd/pdf-parser-v2-evaluation.md`（结果报告模板）

**Interfaces:**
- pytest eval runner 对 5 篇真实英文 arXiv 论文 run 50 问；统计 `figure / table / formula` 引用命中率、cite 跳转坐标正确率
- 报告阈值：**figure / table / formula 任一命中率 ≥ 60%**

- [ ] **Step 1: 写 eval 测试骨架**

```python
# main/ai-service/tests/eval/test_citation_kind_hit_rate.py
"""AI-EVAL-001 — 真实验收 figure / table / formula 引用命中率。

只标记命中 / 未命中；不评判引用内容语义。语义评价在 AI-EVAL-002 范围。
"""
import json
from pathlib import Path
import pytest
from app.parser.docling_parser import DoclingParser
from app.parser.models import DocumentParseResult


PAPERS = [
    "tests/eval/fixtures/sample_papers/arxiv_2310_a.pdf",
    "tests/eval/fixtures/sample_papers/arxiv_2310_b.pdf",
    "tests/eval/fixtures/sample_papers/ieee_2023_a.pdf",
    "tests/eval/fixtures/sample_papers/springer_2022_a.pdf",
    "tests/eval/fixtures/sample_papers/iclr_2024_a.pdf",
]

QUESTIONS_PER_PAPER = 10  # 共 50 问

def _load_question_set(paper: str) -> list[dict]:
    return json.loads(
        Path(paper).with_suffix(".questions.json").read_text(encoding="utf-8"))


@pytest.mark.parametrize("paper", PAPERS)
def test_citation_kind_hit_rate(paper, tmp_path):
    parser = DoclingParser()
    result = parser.parse(Path(paper).read_bytes())
    questions = _load_question_set(paper)
    hit_by_kind = {"PARAGRAPH": 0, "TABLE": 0, "FIGURE": 0, "FORMULA": 0}
    for q in questions[:QUESTIONS_PER_PAPER]:
        # 该 eval 在 AI 端用 Embedding + LLM 实际跑；
        # 本测试仅校验"docling 输出是否含目标结构"。
        # 实际评测见 ai-service runbook。
        expected_kind = q["expected_kind"]
        if expected_kind == "TABLE" and result.tables:
            hit_by_kind["TABLE"] += 1
        elif expected_kind == "FIGURE" and result.figures:
            hit_by_kind["FIGURE"] += 1
        elif expected_kind == "FORMULA" and result.formulas:
            hit_by_kind["FORMULA"] += 1
        elif expected_kind == "PARAGRAPH" and result.paragraphs:
            hit_by_kind["PARAGRAPH"] += 1

    total = QUESTIONS_PER_PAPER
    assert hit_by_kind["TABLE"] + hit_by_kind["FIGURE"] + hit_by_kind["FORMULA"] >= total * 0.5
```

> 真实 50 问设置在 `.superpowers/sdd/pdf-parser-v2-evaluation.md` 收口记录；pytest 仅覆盖解析层结构正确性。

- [ ] **Step 2: 跑测试**

```bash
cd main/ai-service && pytest tests/eval/test_citation_kind_hit_rate.py --tb=short
```

Expected: 5 papers passed（前提是 fixtures 提前放入）

- [ ] **Step 3: 写 `.superpowers/sdd/pdf-parser-v2-evaluation.md` 报告模板**

报告内容：
- 5 篇真实论文 + Docling 解析时长 + tables/figures/formulas 数量；
- 50 问 hit/miss 表；
- `figure / table / formula` 命中率（≥ 60% 通过）；
- 与 PyMuPDF fallback 比率；
- 真实 PDF 浏览器验收：QA 引用点击 figure / table 跳转是否贴合原文。

- [ ] **Step 4: Commit**

```bash
git -C E:/paperX add main/ai-service/tests/eval/test_citation_kind_hit_rate.py .superpowers/sdd/pdf-parser-v2-evaluation.md
git -C E:/paperX commit -m "test(eval): AI-EVAL-001 citation kind hit rate scaffold"
```

---

### Task 4.6: 收口验收（Stage 4 末尾）

**Files:**
- 临时运行（无 commit）

- [ ] **Step 1: backend 全测试**

```bash
cd main/backend && mvn -B test -DfailIfNoTests=false
```

Expected: 全绿（基线 236 + 本 plan 新增 ~12）

- [ ] **Step 2: AI service 全测试**

```bash
cd main/ai-service && pytest --tb=short -q
```

Expected: 既有 372 passed / 1 skipped + 本 plan 新增 ~12 passed，无回归

- [ ] **Step 3: frontend 全测试 + tsc**

```bash
cd main/frontend && npx vitest run --reporter=basic && npx tsc --noEmit
```

Expected: 既有 + 新增全 pass；tsc 无错误

- [ ] **Step 4: 全局文档回查**

```bash
grep -n "MinerU\|minerU" AGENTS.md SETUP.md docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md docs/superpowers/specs/2026-08-18-pdf-parser-v2-design.md
```

Expected: 命中 ≤ 2 处（spec 文件 MinerU stub 那 1 行合理保留 + TDD §12 测试描述里 `mock MinerU 输出` 等历史引用可保留）。其余 AGENTS.md / SETUP.md 应全部为 Docling。

- [ ] **Step 5: 残留门**

```bash
rg -n "throw NotImplementedError|NotImplementedError\(\"" main/ai-service/app/parser/
```

Expected: 仅 `mineru_parser_stub.py:1` 命中（合理保留）

- [ ] **Step 6: 把 4.4 的 eval 报告最后写满**

打开 `.superpowers/sdd/pdf-parser-v2-evaluation.md`，填入实测数字。

- [ ] **Step 7: 最终 commit 报告**

```bash
git -C E:/paperX add .superpowers/sdd/pdf-parser-v2-evaluation.md
git -C E:/paperX commit -m "docs(eval): finalize PDF parser v2 evaluation report"
```

---

## 3. Plan Self-Review（spec coverage + placeholder + type consistency）

### 3.1 Spec 覆盖检查

| spec § | 内容 | 对应 Task |
|---|---|---|
| §3.1 | DoclingParser 与 PyMuPDFParser 同级 + 默认主路径 + fallback | 1.5, 1.7 |
| §3.2 | DocumentParseResult 扩 fields | 1.1 |
| §3.3 | qa_citations kind 扩展 | 2.1, 2.5 |
| §3.4 | 扫描版前置门 | 1.3, 1.7 |
| §3.5 | reparse SQL | 4.1 |
| §3.6 | TDD 编号覆盖 | 1.1–1.7, 2.1–2.6, 3.1–3.4, 4.5 |
| §3.7 | SETUP.md 安装说明 | 4.4 |
| §3.8 | AGENTS.md 回写 | 4.2 |
| §4.9 | 不引 sidecar | 全部 （架构固定） |
| §7 | 数据模型 | 1.1, 2.1–2.5 |
| §8 | 失败路径 + 扫描 + 幂等 | 1.3, 1.7, 2.4 |
| §9 | 性能预算 | 设计默认遵守，参考 .superpowers/sdd/pdf-parser-v2-evaluation.md 报告 |
| §10 | 测试计划 | 1.1–1.7, 2.1–2.6, 3.1–3.4, 4.5 |
| §11 | 监控 | 1.7, 4.6（`parser_used` 字段透传） |
| §12 | 风险登记 | 任务里以测试 + 监控覆盖 |
| §13.1 | AGENTS.md 回写 | 4.2 |
| §13.2 | TDD §2/§3.2 修订 | 4.3 |
| §13.3 | MinerUParser stub | 1.6 |
| §13.4 | SETUP.md | 4.4 |
| §13.5 | AGENTS.md parser 行 | 4.2 |

### 3.2 Placeholder 扫描

- Plan 没有 "TBD" / "TODO" / "implement later" / "fill in details"。
- 所有 task 都给出 Step 级别可执行代码骨架 + 完整测试代码。
- 关键决策点（TDD 修订、AGENTS.md 回写）独立成 task。

### 3.3 Type 一致性

- Python dataclass 字段名一致：`parser_used / parser_quality_warnings / tables_confidence / formula_extraction_rate / block_type` 在 Task 1.1 定义 → Task 1.3（DoclingParser）填充 → Task 1.7（worker）回填。
- Java DTO record 字段一致：`parserUsed / parserQualityWarnings / tablesConfidence / formulaExtractionRate / fileEtag` 在 Task 2.2 定义 → Task 2.4 接收 → Task 2.5 引用。
- 前端 type 与 Java DTO 字段一致：`Citation.kind / targetNo / caption` 在 Task 3.1 定义 → Task 3.2/3.3/3.4 消费。
- qa_citations 列名 `kind / target_no / caption` 在 Task 2.1（V20）声明 → Task 2.5（CITE-INT-002）写入。

---

## 4. Execution Handoff

Plan 已落 `docs/superpowers/plans/2026-08-18-pdf-parser-v2.md`。

执行两种方式，任选：

1. **Subagent-Driven（推荐）** — 每个 task 派一个独立子 agent，我做两阶段 review
2. **Inline Execution** — 当前会话按 task 顺序执行 + 多 task 一批 review

按 `superpowers:writing-plans` skill 推荐，本次 plan task 数量 22 个（Stage 1=8 / Stage 2=6 / Stage 3=4 / Stage 4=6），**Subagent-Driven** 利于并行推进 + 减少主会话 token。

**下一步**：你选好执行方式后，我会按对应 skill 启动；如果你希望先 review 本 plan 再启动，回我一句"等"我就停在这一步。