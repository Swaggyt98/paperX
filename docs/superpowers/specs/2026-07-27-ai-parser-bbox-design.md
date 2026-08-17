# PaperX AI 解析器 bbox 提取与全量重解析（修补 v2 计划数据缺口）

> 已被 `docs/superpowers/specs/2026-08-13-dynamic-pdf-citation-highlight-design.md` 取代；本文仅保留用于历史决策追溯，不再作为当前实现依据。

日期：2026-07-27

## 背景

`2026-07-27-citation-pdf-highlight-v2` 计划三阶段全部完成，自动化 smoke 通过 `CITE-E2E-001/002`，但真实端到端验证失败：所有 157 个 `paper_paragraphs.bbox_json` 都是 NULL，QA 引用跳转后 `CitationDetail.bbox` 为 null → `citationBbox` 不构造 → `PaperReaderLayout` 走 `PdfPreviewPanel` iframe fallback → **Stage 3 视觉高亮永远不可见**。

### 根因

`main/ai-service/app/parser/` 模块从未设计 bbox 输出：

- `models.py` 的 `ParsedParagraph` dataclass 字段：`page_no, paragraph_index, text`，**无 bbox**
- `provider.py` 的 `FallbackPdfParser`：
  - `pypdf.page.extract_text()` 只拿 text，不拿 bbox
  - `pdftotext -layout` 也没 bbox
  - MinerU 未启用
- `_extract_paragraphs` 用 `\n\n` 切段，丢失原始 PDF 坐标

`main/backend/src/main/java/com/paperx/paper/PaperParseCallbackRequest.PaperParseParagraphRequest` 也只有 `pageNo, paragraphIndex, text`，**无 bbox**。`PaperRepository.replaceParagraphs` SQL 不写 bbox_json。

### 用户反馈（手动复核后）

> 我现在还是只能跳到引用位置但是没有高亮提示... 既然是没完成的残缺功能肯定是要修的。

接受 v2 plan 设计遗漏，确认必须修。

## 目标

1. AI 解析器在解析 PDF 时输出段落级 `bbox = [x0, y0, x1, y1]`（PDF pt，左下角原点，与 Stage 3 HighlightedPdfPage 一致）
2. bbox 沿 AI → Backend callback → MySQL 全链路传递并写入 `paper_paragraphs.bbox_json`
3. 所有已有论文（含新上传）触发重新解析，自动产出真实 bbox
4. QA 引用跳转后真实叠加 bbox 高亮矩形（Stage 3 视觉可用）

## 非目标

- 不启用 MinerU（当前未启用，且 plan 里说"MinerU 优先"但实际 fallback）
- 不改 Embedding 链路（Milvus 向量基于 chunk text，与 bbox 无关）
- 不动 Stage 1/2/3 的前端 / 后端 PDFBox 代码（已完整）
- 不改 `paper_paragraphs` schema（`bbox_json JSON` 字段已存在）
- 不改 Paper 列表 / 详情 / 删除 / 引用 API 返回结构（`CitationDetail.bbox` 已存在，只是数据库数据 NULL）

## 数据模型

### AI 服务（dataclass 扩展）

```python
# app/parser/models.py
@dataclass(frozen=True)
class ParsedParagraph:
    page_no: int
    paragraph_index: int
    text: str
    bbox: list[float] | None  # 新增：[x0, y0, x1, y1]，PDF pt，左下角原点；不可用时 None
```

### Backend callback（DTO 扩展）

```java
// PaperParseCallbackRequest.java
public record PaperParseParagraphRequest(
        Integer pageNo,
        Integer paragraphIndex,
        String text,
        List<Double> bbox  // 新增：[x0, y0, x1, y1]；不可用时 null
) {}
```

### MySQL

`paper_paragraphs.bbox_json JSON` 字段已存在，schema 不变。SQL 写入新增：

```sql
INSERT INTO paper_paragraphs (paper_id, page_no, paragraph_index, text, bbox_json, created_at)
VALUES (?, ?, ?, ?, ?, current_timestamp)
```

## 关键技术

### pypdf 词级 bbox 提取

```python
from pypdf import PdfReader
reader = PdfReader(BytesIO(content))
for index, page in enumerate(reader.pages):
    # 现有：text = page.extract_text() or ""
    # 新增：
    words = page.extract_words()  # [{"text": ..., "x0": ..., "y0": ..., "x1": ..., "x1": ...}, ...]
    # words 的坐标系是 PDF user space（左下角原点，y 向上）
    # 与 PDFBox + Stage 3 HighlightedPdfPage 一致
```

### 段落 bbox 合并

按现有 `_split_paragraphs` 用 `\n\n` 切文本，对每个段落：
1. 找出该段落文本覆盖的 word 列表（用文本匹配或段落边界推断）
2. 段落 bbox = `min(x0), min(y0), max(x1), max(y1)` of words in paragraph

**简化策略**（避免文本匹配复杂度）：
- 按页面所有 words 的 y 坐标分组（同一行的 words y 接近）
- 按行重组段（连续空行分隔）
- 段落 bbox = 段内所有 words 的 bbox 合并

**更简化**（推荐首版）：
- 页面所有 words 按出现顺序拼接
- 切段时按 `\n\n` 切文本，对每个段落找该文本对应的 words（基于 word 文本前缀匹配或简单字符串切分）
- 段落 bbox = 段内 words 的 bbox 合并
- 找不到匹配的段落（如切段边界不在 word 边界）→ bbox=None，不影响功能

### pdftotext fallback

`_parse_with_pdftotext` 没有 bbox 能力，`bbox = None`，写入 DB 为 NULL。论文走 pdftotext fallback 的不回退功能，但 Stage 3 视觉不可用。

### callback payload 序列化

`backend_client.py` `report_success` 序列化 paragraph 时增加 `bbox` 字段（list 或 None）。Backend DTO 反序列化后 `bbox_json = bbox == null ? null : JSON`。

### Backend Repository 写入

`PaperRepository.replaceParagraphs` 修改 batchUpdate 增加 bbox_json 参数（与 page_no, paragraph_index, text 同位置）。MySQL `JSON` 类型用 `setObject(idx, jsonString, Types.OTHER)` 或 `setString`（jdbc 默认支持 JSON 列）。

## 一次性重解析

不动 PDF 文件（MinIO 里的对象还在）。直接给所有 PARSED 论文重新 INSERT paper_parse_tasks：

```sql
INSERT INTO paper_parse_tasks (paper_id, status, created_at)
SELECT p.id, 'PENDING', current_timestamp
FROM papers p
WHERE p.status = 'PARSED';
```

AI Worker 消费 RabbitMQ 消息后调新 parser（含 bbox 提取）→ 重写 `paper_paragraphs`（含 bbox_json）。Embedding 链路不需要重跑（Milvus 向量与 bbox 无关）。

注意：解析是异步任务，157 篇论文可能需要数分钟到十几分钟处理时间。AI Worker 必须启动。

## 阶段划分

| 阶段 | 目标 | 主要产物 |
|---|---|---|
| 1 | AI parser 加 bbox 输出（含单测） | `models.py` 改 + `provider.py` pypdf 提取 + `tests/test_parser_bbox.py` |
| 2 | AI → Backend callback payload 加 bbox | `backend_client.py` 序列化 |
| 3 | Backend DTO + Repository 写 bbox_json | `PaperParseCallbackRequest` + `PaperRepository.replaceParagraphs` + callback 单测 |
| 4 | 全量回归 + 一次性重解析 SQL + AGENTS.md 更新 | SQL 脚本 + 手动复验 |

## 测试编号

| 编号 | 描述 |
|---|---|
| `PARSER-UNIT-001` | `FallbackPdfParser` pypdf 路径输出段落 bbox，非 None，范围合理 |
| `PARSER-UNIT-002` | 段落 bbox = `min(x0), min(y0), max(x1), max(y1)` of words in paragraph |
| `PARSER-UNIT-003` | pypdf 拿不到词（如加密 PDF）→ paragraph bbox=None，不崩 |
| `CALLBACK-API-001` | Backend callback DTO 接受 bbox=null 与 bbox=[x0,y0,x1,y1] |
| `REPO-UNIT-001` | `PaperRepository.replaceParagraphs` 写 bbox_json 正确（SELECT 回来比对） |

## 文件结构

### 新建

- `main/ai-service/tests/test_parser_bbox.py`
- `main/ai-service/tests/fixtures/single_page.pdf`（测试 fixture）
- `main/backend/src/test/java/com/paperx/paper/PaperParseCallbackBboxTest.java`
- `docs/scripts/reparse-all-parsed-papers.sql`（一次性重解析 SQL）

### 修改

- `main/ai-service/app/parser/models.py`（ParsedParagraph 加 bbox）
- `main/ai-service/app/parser/provider.py`（pypdf 提取 + 段落合并）
- `main/ai-service/app/core/backend_client.py`（callback payload 加 bbox）
- `main/backend/src/main/java/com/paperx/paper/PaperParseCallbackRequest.java`（PaperParseParagraphRequest 加 bbox）
- `main/backend/src/main/java/com/paperx/paper/PaperRepository.java`（replaceParagraphs 写 bbox_json）
- `main/backend/src/test/java/com/paperx/paper/PaperParseCallbackApiTest.java`（既有测试增加 bbox 断言）
- `E:\paperX\AGENTS.md`（进度更新）

### 不变

- 前端 Stage 1/2/3 所有代码
- PDFBox 渲染链路
- Embedding / Retrieval / Agent 链路
- MinIO / RabbitMQ / MySQL / Milvus 配置

## 风险

| 风险 | 缓解 |
|---|---|
| pypdf `extract_words()` 在某些 PDF 上抛异常（加密、损坏） | 单测覆盖；fallback bbox=None；不阻断解析 |
| 文本切段边界不在 word 边界 → bbox 匹配失败 → 全部 bbox=None | 简化匹配（按出现顺序扫描 word 拼接 vs 段落文本，超过阈值重置）；最坏情况 bbox=None，不影响 Stage 3 之外的链路 |
| 157 篇论文重解析消耗 RabbitMQ 队列 / AI Worker 时间 | 一次性脚本，单 Worker 串行处理；监控 RabbitMQ 队列长度 |
| MySQL JSON 列写入兼容性 | jdbc 默认支持 JSON 类型；如失败回退 `JSON_QUOTE()` 或 `CAST(? AS JSON)` |
| 重解析过程中 QA 用户可能看到旧数据 | 157 篇都是 paperx_qa_other (1001) 和 paperx_qa_owner (1006) 的，不影响隔离；用户感知是"高亮慢慢出现" |
| 新代码对 MinerU 路径（未启用）的影响 | 当前 MinerU 未启用，不影响；plan 不扩展 MinerU 范围 |
