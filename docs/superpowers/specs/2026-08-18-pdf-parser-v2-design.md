# PaperX PDF 解析器 v2 设计（Docling 主路径 + 图表 / 公式引用）

日期：2026-08-18
状态：设计中
取代：本设计不取代任何历史 spec；它新建一条 v2 主路径，前两轮 PyMuPDF+bbox 设计仍作历史决策留档。

## 1. 背景

PaperX 当前 PDF 解析链路仅能满足 PDF 在线阅读与段落级行级 bbox 高亮需求，但缺少 TDD §12 中 `PARSER-INT-001 / PARSER-INT-004` 承诺的企业级能力：

- `app/parser/provider.py` 仅有 `PyMuPDFParser`，输出 `pages + paragraphs + location + parse_quality`；
- `DocumentParseResult` 没有 `tables / formulas / figures` 字段；
- `qa_citations.kind` 没有 `TABLE / FIGURE / FORMULA`；
- 没有扫描版前置检测；
- 没有解析质量分级与 fallback 监控；
- `requirements.txt` 只有 `PyMuPDF==1.28.0`，没有高级 layout parser；
- SETUP.md 也没有相关安装说明。

过去三轮 PDF 解析 spec 都明确把"高级 parser 接入"列为非目标，并预留 `ParserProvider` 抽象。本次按讨哥决策引入 in-process 高级 layout parser 主路径，并以 PyMuPDF / pdfplumber 作 fallback 链。

本设计依据讨哥界定："图表"=`{Figure, Table}`，"公式"=`{display formula, inline formula}`，三者都要被记录位置并能作为 QA 引用证据点击跳转到 PDF 对应位置。

## 2. 需求依据

PRD：
- §10.6 公式与表格解析（MVP 需要支持公式和表格解析，对 AI 论文优先解析实验表格中的指标 / 数据集 / baseline / SOTA 对比 / 消融实验结果；图片解析 MVP 暂不作为明确要求）。
- §13 PDF 高亮（用户点击引用时跳转到 PDF 对应页，并高亮对应段落）。
- §24.3 PDF 解析失败风险（扫描版、复杂排版、公式表格导致解析质量下降；优先优化实验表格解析）。
- 第 2 周里程碑（完成表格与公式解析）。

TDD：
- §2 技术栈表格「PDF 解析 | MinerU 优先，PyMuPDF/pdfplumber 补充 | 通过 ParserProvider 抽象统一输出」。本 spec 建议把该行语料改为"主路径 = Docling，fallback = PyMuPDF/pdfplumber"，TDD §2 表格同步微调在 §13 跟进项列出。
- §3.2 Python AI 服务 parser 模块职责（MinerU/fallback 解析、扫描版检测、解析质量评分；本 spec 把"MinerU"按接口名替换为"主路径 ParserProvider"，其他字段不动）。
- §5 测试编号：模块前缀 `PARSER`，测试类型 `UNIT/INT/E2E`。
- §12 测试条款：
  - `PARSER-UNIT-001 (P0)` ParserProvider 接口稳定 — mock 主路径 parser 输出；
  - `PARSER-INT-001 (P0)` 主路径 parser 解析正常论文（英文 AI 论文 fixture） — 输出 pages, blocks, paragraphs, tables, formulas；
  - `PARSER-INT-004 (P1)` 主路径 parser 失败进入 fallback — PyMuPDF / pdfplumber fallback 执行；
  - 本 spec 新增：
    - `PARSER-UNIT-002 (P0)` 扫描版前置门检测 — 当页文本密度低于阈值时返回 `PARSER_SCANNED` 而非进入主路径；
    - `PARSER-INT-002 (P1)` 复杂表格 / inline 公式退化路径 — 当 `parse_quality = LOW` 时自动走 PyMuPDF fallback 二次解析；
    - `PARSER-INT-003 (P1)` Figure caption 抽取 — 从 Docling 输出映射到 `figures[]`。

历史决策承接：
- `docs/superpowers/specs/2026-08-13-dynamic-pdf-citation-highlight-design.md` §7.1（`ParserProvider` 边界、后续 MinerU 优化步骤）。本 spec 在该边界上完成第 1+2 步（实现 `DoclingParser`；将 Docling 的段落与版面位置转换为统一 `location`），并把步骤 3（后续 `MinerUParser` 参考实现）作为 §13 跟进项。
- `docs/superpowers/specs/2026-07-27-ai-parser-bbox-design.md`（PyMuPDF `bbox_json` 字段与时延字段）。本 spec 把该 schema 作为兼容基线，不修改 `paper_paragraphs.bbox_json` 列。

## 3. 目标

1. 在 `app/parser/provider.py` 中新增 `DoclingParser`，与 `PyMuPDFParser` 同级实现 `ParserProvider` 协议；主路径默认 `DoclingParser`，失败按 fallback 链降级。
2. 扩展 `DocumentParseResult` 输出模型，新增 `tables[] / formulas[] / figures[]` 与段落级 `block_type`；新增 `parser_used`、`parser_quality_warnings`、`tables_confidence`、`formula_extraction_rate` 字段。
3. 扩展 `qa_citations` 表与 Backend API，新增 `kind ∈ {PARAGRAPH, TABLE, FIGURE, FORMULA}` 与 `target_no`、`caption` 字段；前端点击引用按 `kind` 走一致的跳转链路。
4. 在 `PaperParseWorker.handle` 入口加入扫描版前置检测门（基于 PyMuPDF 文本密度），命中阈值直接 `report_failure(PARSER_SCANNED, ...)`，不消耗主路径模型。
5. 提供一键 reparse 现有 PARSED 论文的 SQL 脚本（沿用 `docs/scripts/reparse-all-parsed-papers.sql` 模板），新解析结果填入新字段，不重做 Embedding，不修改 `paper_paragraphs` 主键定位。
6. 接入 `PARSER-UNIT-001 / PARSER-INT-001 / PARSER-INT-004` 三条 TDD 编号测试，并新增 `PARSER-UNIT-002 / PARSER-INT-002 / PARSER-INT-003`。
7. 在 SETUP.md 增加 Docling 安装、首次运行模型权重预下载、CPU/GPU 选择说明，并在 `requirements.txt` 锁定版本。
8. AGENTS.md 在 spec 落定同日回写一段全局范围声明（科研助手仅解析科研论文 PDF），见 §13 跟进项。

## 4. 非目标

- 不引入 sidecar service（Grobid、MinerU HTTP 等）；与 AGENTS.md "不要为 MVP 提前创建微服务网关" 一致。
- 不实现 MinerU 完整 provider；spec 内预留 `MinerUParser` 接口注释与一参 stub 测试，作为后续顶配解析器的接入点。
- 不做图像视觉理解（不识别柱/线/饼等 chart 子类型；不 OCR 图内小字；不生成"看图说话"描述）。
- 不做引文网络抽取、参考文献字段抽取、自动归类、Springer / arXiv 分类识别。
- 不修改 `paper_paragraphs` 主表 schema；新增字段通过 `location_json`、`caption_text` 等扩展字段承载，避免 V 迁移叠加。
- 不重做 Embedding；公式 LaTeX 不进 chunk，公式只参与"看到位置 + 被引用"。
- 不在本 spec 实现用户手动切换 parser 的前端页面（运营层面 `paperx-ai` 启动参数 `PAPERX_PARSER_PRIMARY` 切换，spec 内只在 §10 写为运维口径）。
- 不破坏前端 PDF.js 阅读器与 Backend Range 304 缓存；解析层与渲染层契约不变。
- 不解决中文学术期刊论文 edge case；退化路径走 PyMuPDF fallback，不破约。
- 不实现自定义模型 fine-tune 或自定义 layout 训练。

## 5. 方案选择

### 5.1 采用：Docling in-process Provider

`DoclingParser` 在 `PaperParseWorker` 进程内通过 `lazy import` 加载 `docling` 库（首次 `parse()` 时 import + 加载模型权重），与 `PyMuPDFParser` 同源。fallback 链：主路径抛异常 → 切 `PyMuPDFParser` → 再失败切 `pdfplumber`；每段记录 `parser_used ∈ {DOCLING, PYMUPDF, PDFPLUMBER}`。

选择原因：

- Docling IBM Research 开源，MIT License，企业商用可行；
- 模型权重大小约 500 MB（ONNX runtime，CPU 可跑）；
- 单论文延迟 CPU 10–30s / 100 页，相对 MinerU 的 60–180s 提 5–10 倍；
- 冷启动延迟 5–10s，相对 MinerU 30–60s 提 6 倍；
- 对英文 arXiv / IEEE / ACM 双栏论文 layout 识别 95%+ 一致；
- DoclingDocument 模型结构清晰，可一次性映射到 `DocumentParseResult` 统一契约；
- 文档透明度允许 schema 推导与可视化（CLI 输出 JSON 可走 e2e 验证）。

### 5.2 不采用：MinerU in-process Provider

TDD §2 表格原写"MinerU 优先"。本 spec 不沿用，原因：

- CPU 单论文延迟 60–180s 落在用户体验"分钟级"，违反讨哥"用户体验优先"约束；
- 依赖体积 1–2 GB（PyTorch + DocLayout-YOLO + RapidOCR），在 Windows 本地 `paperx-ai` Conda 环境部署与 conda solve 不稳定；
- 与 docling 重叠能力，docling 90% 体验一致；
- 后续真要切到 MinerU 是 refactor（同 `ParserProvider` 协议），spec 内预留接口即可，不阻塞当前 spec。

### 5.3 不采用：Grobid sidecar + PyMuPDF

Grobid 提供学术论文 layout 元数据（TEI-XML），延迟 < 15s / 100 页最低，但需要起 Java sidecar 服务并改 `docker-compose.yml`，与 AGENTS.md "MVP 不拆微服务" 约束冲突。

### 5.4 不采用：PyMuPDF 启发增强（不上 ML）

纯 PyMuPDF + 字体 / 矢量 / 文字密度启发。延迟 < 5s，但公式 LaTeX 不能抽取、复杂表格不能解析、Figure caption 强依赖字体启发。破 TDD §12 PARSER-INT-001 红线。

## 6. 总体架构

```mermaid
flowchart LR
  subgraph FS["Frontend (Browser)"]
    UI[论文阅读器 / QA]
  end
  subgraph BE["Backend (Java, :8080)"]
    PC[PaperController]
    PB[(MySQL paper_paragraphs<br/>+ V20 三张承载表<br/>paper_figures / paper_tables / paper_formulas)]
    QC[(qa_citations<br/>+ 新增 kind, target_no, caption)]
    MQ[(RabbitMQ paperx.paper.parse)]
    CC[ParseCallbackController]
  end
  subgraph AI["AI service (Python, '客户端' / start_parse.bat)"]
    direction TB
    CONS[PaperParseConsumer]
    GATE{{Scanned Gate<br/>PyMuPDF 文本密度}}
    PROV{ParserProvider}
    DOC[DoclingParser<br/>本轮主路径]
    PYPY[PyMuPDFParser<br/>fallback 1]
    PDFP[pdfplumber parser<br/>fallback 2]
    CALL[ParseCallbackClient]
    HASH{{file_etag 幂等}}
  end
  subgraph OBJ["对象存储 / 池"]
    MN[(MinIO PDF bytes)]
    MW[(模型权重本地缓存)]
  end

  UI -- upload --> PC
  PC --> PB
  PC -- 入桶 --> MN
  PC -- 发任务 --> MQ
  MQ --> CONS
  CONS -- 拉文件 --> MN
  CONS --> GATE
  GATE -- LOW --> CALL
  GATE -- OK --> PROV
  PROV -- 默认 --> DOC
  DOC -. 抛异常 .-> PYPY
  PYPY -. 抛异常 .-> PDFP
  DOC -. lazy import .-> MW
  PROV --> HASH
  HASH -- etag 不变 --> CALL
  HASH -- etag 变化 --> CALL
  CALL --> CC
  CC --> PB
  CC --> QC
  UI -- 引用按 kind --> PC
```

部署形态与现在 100% 一致：单一 Python 进程（`start_parse.bat`）、单一 Java 进程（8080）、单一 Browser。不新增 sidecar。

## 7. 数据模型

### 7.1 AI 服务扩展（`app/parser/models.py`）

```python
BlockType = Literal["TEXT", "TABLE", "FIGURE", "FORMULA"]
ParserUsed = Literal["DOCLING", "PYMUPDF", "PDFPLUMBER", "SCANNED"]


@dataclass(frozen=True)
class ParsedFigure:
    figure_no: int            # 1-based, scoped to paper
    caption: str
    page_no: int
    bbox: tuple[float, float, float, float]  # [x0, y0, x1, y1] PDF 用户空间，左下原点


@dataclass(frozen=True)
class ParsedTable:
    table_no: int
    caption: str
    page_no: int
    bbox: tuple[float, float, float, float]
    rows: tuple[tuple[str, ...], ...]   # 结构化行；header 在 rows[0]


@dataclass(frozen=True)
class ParsedFormula:
    formula_no: int
    page_no: int
    bbox: tuple[float, float, float, float]
    latex: str | None           # display = 必填, inline = 可空
    display_mode: Literal["display", "inline"]


@dataclass(frozen=True)
class DocumentParseResult:
    page_count: int
    paragraph_count: int
    pages: list[ParsedPage]
    paragraphs: list[ParsedParagraph]
    parse_quality: Literal["OK", "WARN", "LOW"]

    # ====== 本 spec 新增 ======
    tables: tuple[ParsedTable, ...] = ()
    formulas: tuple[ParsedFormula, ...] = ()
    figures: tuple[ParsedFigure, ...] = ()
    parser_used: ParserUsed = "DOCLING"
    parser_quality_warnings: tuple[str, ...] = ()
    tables_confidence: float | None = None    # 0.0 ~ 1.0；fallback 路径可能为 None
    formula_extraction_rate: float | None = None  # ratio of formulas with non-None latex
```

`ParsedParagraph` 增加 `block_type: BlockType` 默认 `"TEXT"`，与 `location.lineRects` 协作便于精确跳转。

### 7.2 Backend 持久化（`paper_paragraphs` 与新增承载表）

- `paper_paragraphs.bbox_json` 沿用，不变。
- `paper_paragraphs.block_type VARCHAR(16) NOT NULL DEFAULT 'TEXT'` 加在 V20 迁移末尾（与现有 8-13 那次 PDF 高亮 V19 paper_tags 迁移不冲突）。
- 新增承载表（V20 同一迁移创建）：

```sql
CREATE TABLE paper_figures (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  paper_id BIGINT NOT NULL,
  figure_no INT NOT NULL,
  caption TEXT,
  page_no INT NOT NULL,
  bbox_json JSON NOT NULL,
  UNIQUE KEY uk_paper_figure (paper_id, figure_no),
  CONSTRAINT fk_fig_paper FOREIGN KEY (paper_id) REFERENCES papers(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE paper_tables (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  paper_id BIGINT NOT NULL,
  table_no INT NOT NULL,
  caption TEXT,
  page_no INT NOT NULL,
  bbox_json JSON NOT NULL,
  rows_json LONGTEXT NOT NULL,    -- JSON 序列化的 tuple[tuple[str,...]]
  UNIQUE KEY uk_paper_table (paper_id, table_no),
  CONSTRAINT fk_tab_paper FOREIGN KEY (paper_id) REFERENCES papers(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE paper_formulas (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  paper_id BIGINT NOT NULL,
  formula_no INT NOT NULL,
  page_no INT NOT NULL,
  bbox_json JSON NOT NULL,
  latex TEXT,
  display_mode VARCHAR(16) NOT NULL DEFAULT 'display',
  UNIQUE KEY uk_paper_formula (paper_id, formula_no),
  CONSTRAINT fk_form_paper FOREIGN KEY (paper_id) REFERENCES papers(id) ON DELETE CASCADE
) ENGINE=InnoDB;
```

- `qa_citations` 表 V20 迁移新增列：`kind VARCHAR(16) NOT NULL DEFAULT 'PARAGRAPH'`、`target_no INT NULL`、`caption TEXT NULL`；保留旧 `paragraph_id` 与 `bbox_json`。
- `paper_paragraphs` 删除链路已经由 V13 deletion_jobs 编排（DELETION 联动），V20 三张新增表通过外键 `ON DELETE CASCADE` 同步清理，DeletionService 单测补一案。

### 7.3 Backend ↔ Java Service 边界（OpenAPI 不变，新增可选字段）

- `PaperParseResultDto` 新增可选字段（与 `DocumentParseResult` 一一对应；null 表示该解析器未产出该结构）：
  - `tables: List<PaperParseTableDto>`
  - `formulas: List<PaperParseFormulaDto>`
  - `figures: List<PaperParseFigureDto>`
  - `parserUsed`, `parserQualityWarnings`, `tablesConfidence`, `formulaExtractionRate`
- Java Backend `PaperParseCallbackRequest` schema 同步；既有 `reportSuccess` 客户端路径保持兼容，新增字段允许 null。
- Frontend `PaperParseSuccess` 类型同步（`lib/api.ts`），新增 `tables / formulas / figures / parserUsed`。
- Java 持久化层（`PaperRepository.replaceParagraphs` + 新增 `replaceParsedArtifacts`）单测。

### 7.4 前端展示（不破旧路径）

- 论文阅读器（`PaperReaderLayout`）：当 `citation.kind = TABLE | FIGURE | FORMULA` 时按 `kind` 分发到对应的高亮层：
  - `kind = FIGURE`：高亮 `figure.bbox`，右侧 tooltip 显示 caption；
  - `kind = TABLE`：高亮 `table.bbox`，caption + 表格行数据以下拉卡片浮窗显示；
  - `kind = FORMULA`：高亮 `formula.bbox`，tooltip 显示 LaTeX 渲染块（KaTeX on demand）。
- 引用证据卡（`CitationCard`）左侧 icon 增加 `kind` 图标（区分 paragraph / table / figure / formula）。
- 不引入新的弹层体系，沿用 `CitationMapPanel` + `HighlightedPdfPage` 结构（8-13 那次已落）。

## 8. 失败路径与 fallback

### 8.1 解析器 fallback 触发边界

主路径 `DoclingParser.parse` 抛以下异常触发 fallback：

- `docling_core` 库任何未捕获异常（layout 解析失败、模型权重不可达、OOM 等）；
- `parse_quality = LOW` 且 `tables_confidence < 0.6` 或 `formula_extraction_rate < 0.5`：自动复用原 PDF bytes 走 `PyMuPDFParser` 二次解析；
- 解析时长超过 §10 性能预算 2 倍：worker 标记 `parser_quality_warnings += ("TIMEOUT",)` 并切 fallback。

Fallback 顺序：

1. 主路径失败 → `PyMuPDFParser`；
2. PyMuPDF 失败 → `pdfplumberParser`（新增 `PdfplumberParser`，仅 `paragraphs` 输出，**无 tables/formulas/figures**）；
3. 三层都失败 → `report_failure(PARSER_FAILED)`。

每个段落记录 `parser_used`；Backend `paper_paragraphs` 同步在列里加 `parsed_by VARCHAR(16) NOT NULL DEFAULT 'DOCLING'` 字段，监控 fallback 比率。

### 8.2 扫描版前置检测

worker `handle()` 入口调用 `ScannedGate.detect(content)`：

- 用 PyMuPDF 提取每页文本统计；
- 阈值：`pages_with_text_density_below_50_chars = X` 比例 > 70% **且** `pages_with_image_area_ratio > 0.3`；
- 命中 → `report_failure(PARSER_SCANNED, "PDF is image-based; please upload text-based version or use OCR")`，`parser_used = SCANNED`；
- 不命中 → 进主路径。

扫描版检测本身只走 PyMuPDF 一次文本提取，CPU 单篇 100 页 < 1s。

### 8.3 幂等与重解析

- `parse_task_id` 仍由 Backend 单调生成；
- `paper_id + file_etag`（MinIO object 的 MD5）作为 `PaperParseWorker.handle` 的幂等键：etag 不变且 DB 中已有 `parser_used` 时，跳过再解析直接 callback 成功（用于重复上传同一文件）；
- 一键 reparse 脚本（`docs/scripts/reparse-papers-with-advanced-parser.sql`）：对 `papers.parse_status = 'PARSED'` 的 paper 重新插入 `paper_parse_tasks (PENDING)`；异步触发。不重传 PDF、不重新 Embedding。

## 9. 性能预算

| 场景 | 期望 | 上限 |
|---|---|---|
| Docling 加载模型权重（首次 import） | 5s | 10s |
| Docling 解析英文 arXiv 单栏 30 页 | 3s | 8s |
| Docling 解析 IEEE 双栏 30 页 | 5s | 12s |
| Docling 解析 100 页 Springer 复杂表格 | 12s | 30s |
| PyMuPDF 兜底 100 页 | 2s | 5s |
| 扫描版 gate 检测 100 页 | 0.5s | 1.5s |
| 端到端冷启动（从任务入队到 result callback） | = 以上各项之和 | = 以上各项之和 × 1.2 |

确认点：CPU 上 100 页单论文 10–30s 落在用户感知舒适区，与 RabbitMQ 异步消费一致，不阻塞 UI。如未来验出 100 页 > 60s 仍频繁出现，再评估 sidecar 化。

## 10. 测试计划

| 编号 | 类型 | 描述 | Fixture / 覆盖 |
|---|---|---|---|
| PARSER-UNIT-001 (P0) | Unit | mock 主路径 parser 输出，验证 `DocumentParseResult` schema | 新 fixture：`tests/parser/fixtures/docling_mock.json` |
| PARSER-UNIT-002 (P0) | Unit | 扫描版 gate：低文本密度 + 高图像占比 → 返回 `SCANNED` | 新 fixture：`tests/parser/fixtures/scanned_sample.pdf`（人工生成的低密度 PDF） |
| PARSER-INT-001 (P0) | Integration | 用 `DoclingParser` 解析 fixture PDF（英文 AI 论文，3 表 2 图 5 公式）| `tests/parser/fixtures/sample_arxiv_30p.pdf` |
| PARSER-INT-002 (P1) | Integration | 模拟低 confidence → 走 PyMuPDF fallback；验证 `parsed_by` 字段写 PYMUPDF | 用 unit mock 替换 DoclingProvider 实现 |
| PARSER-INT-003 (P1) | Integration | Figure caption 抽取：验证 `figures[].caption` 与原文一致 | fixture: `sample_arxiv_30p.pdf` |
| PARSER-INT-004 (P1) | Integration | 主路径异常 → fallback 链路执行 | unit mock raise + 真实 PyMuPDF/pdfplumber |
| PAPER-INT-010 (新, P0) | Backend | 解析回调写入 `paper_figures / paper_tables / paper_formulas` 表 | 集成 Testcontainers |
| PAPER-INT-011 (新, P0) | Backend | 物理删除论文时三张新表 cascade 干净 | DeletionServiceTest 新案 |
| CITE-INT-002 (新, P0) | Backend | `qa_citations.kind = FIGURE\|TABLE\|FORMULA` 引用创建 / 查询 | CitationServiceTest 新案 |
| CITE-E2E-001 (回归) | Playwright | 引用点击跳转 + 高亮：覆盖 4 种 kind | 沿用 8-13 spec 链路，加 3 case |
| AI-EVAL-001 (新, P1) | AI Eval | 50 问真实验收 `figure / table / formula` 引用命中率 60%+ | 沿用现有 50 问 fixture |

测试新增在 `tests/parser/`；Backend 在 `src/test/java/com/paperx/paper/` 与 `deletion/`；Frontend 在 `src/tests/`（沿用 8-13 mock 模式）。

## 11. 监控与可观察性

- worker 日志：每次 `parse task` 记录 `parser_used` + `parse_quality` + `tables_confidence` + `formula_extraction_rate` + `wall_time_seconds`；
- Backend `admin` 端新增 `GET /api/v1/admin/parser-stats`：按天聚合 fallback 比率、平均解析时长；
- 评估报告：在 `.superpowers/sdd/pdf-parser-v2-evaluation.md` 写入实测结果（5 篇真实论文 × fallback 比率 × QA 引用命中率）。

## 12. 风险登记

| 风险 | 影响 | 缓释 |
|---|---|---|
| Docling 在 Windows 本地 conda 环境 conda solve 失败 | spec 阻塞 | 在 spec 落地当日先用 PoC 脚本验证 `pip install docling` 在 `paperx-ai` Conda 环境成功；失败时降级到 `requirements.txt` 走 `uv pip` 或纯 pip。 |
| Docling 模型权重首次下载需联网 | CI / 离线环境失败 | 预下载脚本 `scripts/download_docling_models.py`，CI 缓存权重到 `paperx-ai-models/` 目录；首次启动加载本地权重。 |
| PDF.js 高亮层不接受 `bbox` 之外的 rectangle | 8-13 那次只看 paragraph bbox | 本 spec 引入新 bbox 复用现有 paper_figures / paper_tables / paper_formulas 字段，不动 PDF.js；前端高亮路径走 `citation.location` 已有 contract。 |
| MinerU / Docling 切换后期望兼容不一致 | 后续 MinerU 替换时 refactor 范围扩大 | 本 spec 在 `provider.py` 顶部加一行注释 + 写一条 `test_provider_protocol.py`，fixture 永久生效，作为后续 MinerU 替换 golden test。 |
| 复杂表格合并单元格数据丢失 | 用户引用表格看不到完整行 | `parse_quality = WARN` 时降级提示；QA prompt 引导 LLM 不要强行把不完整表格当引用证据。 |
| inline 公式抽取 LaTeX 为空 | AI 引用公式但 LaTeX 为 None | `formula_extraction_rate` 指标暴露，sprint 验收监控；inline 公式不强行引用。 |
| 现有 19+ 篇 PARSED 论文 reparse 失败阻塞迁移 | V20 迁移失败回滚 | reparse SQL 异步执行，错误只记录 `paper_parse_tasks.status = FAILED`，不阻塞 V20 迁移本身。 |

## 13. 跟进项

### 13.1 AGENTS.md 回写（spec 落定同日）

在 AGENTS.md "开发约束" 段前插入一段全局范围声明：

> ## PDF 输入范围
>
> 科研助手 AI Agent 处理的 PDF 文件**严格限定为科研论文**（arXiv 预印本、期刊、会议 / workshop 论文、综述、技术报告等学术形态）。系统不做通用 PDF 类型判断、不支持发票 / 合同 / 公文 / 报告类文档；扫描版（含 OCR 痕迹）需要被检测并提示用户解析质量受限，但不作为独立文档类型分支处理。所有 parser 默认读取路径上的措辞基于"科研论文读者"。

回写由 spec 落地 agent 在写完 spec 当次会话统一提交；不另开 plan。

### 13.2 TDD §2 表格修订（手动跟进）

将 TDD §2 "PDF 解析" 行从「MinerU 优先，PyMuPDF/pdfplumber 补充」改为「主路径 = Docling，PyMuPDF/pdfplumber 补充；通过 ParserProvider 抽象统一输出」；§3.2 parser 模块"主要依赖"从「MinerU, PyMuPDF, pdfplumber」改为「Docling, PyMuPDF, pdfplumber」。本 spec 不自动改 TDD，由后续 TDD 整理 patch 单独提交。

### 13.3 MinerUParser 入口预留

在 `app/parser/provider.py` 增加一行注释 + 一参 stub（`MinerUParser` 不传模型权重时抛 `NotImplementedError`），并补一条 unit test：`tests/parser/test_provider_protocol.py::test_mineruparser_stub`。不写完整 MinerU 实现。

### 13.4 SETUP.md 增量

SETUP.md 加一节 "PDF Advanced Parser (Docling)"：

- 列出 `pip install docling` 命令；
- 第一次运行下载模型权重约 500 MB，离线环境走 `scripts/download_docling_models.py`；
- GPU/CPU 选择通过 `PAPERX_PARSER_DEVICE` 环境变量（默认 CPU）。

### 13.5 AGENTS.md 项目骨架更新

AI 服务模块说明 `parser` 行增加：`MinerU 解析、fallback 解析、扫描版检测、解析质量评分 | 用户权限判断 | Docling, PyMuPDF, pdfplumber`。AGENTS.md 与 TDD §3.2 parser 行的修订必须在同一变更里同步。

## 14. 决策追溯

本 spec 不取代任何历史 spec。它建立在以下决策之上：

- `docs/superpowers/specs/2026-08-13-dynamic-pdf-citation-highlight-design.md` §7.1（ParserProvider 边界、后续 MinerU 优化路径）。本 spec 完成 §7.1 第 1+2 步（实现 DoclingParser；位置坐标统一）。
- `docs/superpowers/specs/2026-07-27-ai-parser-bbox-design.md`（PyMuPDF bbox_json 字段）。本 spec 把该字段作为兼容基线。
- TDD §2 §3.2 parser 模块职责。本 spec 把"主路径候选"从 MinerU 改为 Docling，其他字段不动。