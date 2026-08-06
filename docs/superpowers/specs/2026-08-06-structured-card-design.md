# PaperX 结构化阅读卡片（paper_structured_cards）设计

日期：2026-08-06
任务：LOCALA912321-6

## 背景

TDD §6.2 定义 `paper_structured_cards` 表（字段：id, paper_id, research_problem, method, experiment_setup, datasets, baselines, results, conclusions, limitations, recommended_questions），但 V* 迁移与 AI `card_generator` 流水线均未落地：

| 现状 | 备注 |
|---|---|
| MySQL `paper_structured_cards` 表 | ❌ 未创建 |
| Backend Entity/Repository/Service | ❌ 未实现 |
| `PaperDetailResponse` 暴露卡片 | ❌ `card` 字段缺失（仅 paper + paragraphs） |
| AI `card_generator` 模块 | ❌ 未实现 |
| RabbitMQ `paperx.card.generate` 队列 | ❌ 未创建 |
| Frontend `PaperDetail` 卡片 UI | ❌ 未实现 |

TDD §7.3 Paper API 已声明 `GET /api/v1/papers/{paperId}` 响应包含 `card`；§10 FE-E2E-004 要求论文详情页展示「PDF、阅读卡片、摘要、方法、实验表格、局限性」。GRAPH-INT-003（方法-任务-数据集图）也依赖结构化字段作为数据源。

## 目标（本设计覆盖 MVP 范围）

1. Backend：
   - V17 migration 创建 `paper_structured_cards`（含 status / error_message / generated_at 等任务元数据）
   - Entity/Repository：upsert（按 `paper_id` 单行覆盖）+ read
   - Service：`getByPaperId`、`upsertFromGenerator(paperId, fields, errorMessage)`、状态机（`PENDING`/`SUCCEEDED`/`FAILED`）
   - `PaperDetailResponse` 增加 `card` 字段（`PaperStructuredCardResponse`，nullable，未生成时为 `null`）
   - 解析回调（PaperParseCallbackService）成功后通过 `ApplicationEventPublisher` 发布 `PaperParsedEvent`，由 CardOrchestrationService 同步触发 AI RabbitMQ 入队 + 写 `paper_structured_cards` 初行（status=PENDING）。MVP 暂不实现 Single-flight（后续视 AI 调用频率再加锁）。
   - 删除论文/知识库时通过现有 DeletionService 级联删除 `paper_structured_cards`（FK ON DELETE CASCADE）
2. AI `card_generator`（**本次运行延后**）：
   - 新增 `app/card_generator/{models,prompts,worker}.py` 模块，使用现有 `OpenAICompatibleLLMProvider` 从 `paper_paragraphs.text` 抽取 JSON，写回 Backend `/api/v1/internal/papers/{paperId}/structured-card`
   - 新增 RabbitMQ 队列 `paperx.card.generate` 与独立 worker 进程入口
3. Frontend（**本次运行延后**）：
   - `PaperDetail` 页面在解析卡片（`paper.structuredCard`）存在时渲染 9 个折叠面板
   - `PaperDetail` skeleton 占位 + 空态文案

## 非目标

- 不引入新的图谱模块
- 不修改 GraphService；GRAPH-INT-003 留待卡片稳定后再补
- 不改 Eval §10；本任务不引入新的 Eval case
- 不做 PDF 二次解析触发卡片；MVP 仅以解析回调为唯一触发点

## 数据模型

### Flyway V17 migration

```sql
CREATE TABLE paper_structured_cards (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  paper_id BIGINT NOT NULL,
  research_problem TEXT NULL,
  method TEXT NULL,
  experiment_setup TEXT NULL,
  datasets TEXT NULL,
  baselines TEXT NULL,
  results TEXT NULL,
  conclusions TEXT NULL,
  limitations TEXT NULL,
  recommended_questions TEXT NULL,
  status VARCHAR(20) NOT NULL,                 -- 'PENDING' | 'SUCCEEDED' | 'FAILED'
  error_code VARCHAR(64) NULL,
  error_message VARCHAR(1000) NULL,
  generated_at TIMESTAMP NULL,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT fk_paper_structured_cards_paper FOREIGN KEY (paper_id) REFERENCES papers(id) ON DELETE CASCADE,
  INDEX idx_paper_structured_cards_paper (paper_id),
  CONSTRAINT chk_paper_structured_cards_status CHECK (status IN ('PENDING','SUCCEEDED','FAILED'))
);
```

- **状态**：每个 paper 一行，状态机 `PENDING → SUCCEEDED|FAILED`；重试时 AI 调用方负责翻回 `PENDING`
- **字段类型**：所有 9 个内容字段为 `TEXT NULL`（单论文卡片文本一般 < 4 KB，无需 LONGTEXT）；与 TDD §6.2 字段名一致
- **错误码**：`CARD_MODEL_FAILED`、`CARD_SOURCE_NOT_FOUND`、`CARD_INVALID_OUTPUT`（AI 回调时使用）

### Java records

```java
public record PaperStructuredCard(
    Long id,
    Long paperId,
    String researchProblem,
    String method,
    String experimentSetup,
    String datasets,
    String baselines,
    String results,
    String conclusions,
    String limitations,
    String recommendedQuestions,
    String status,
    String errorCode,
    String errorMessage,
    Instant generatedAt,
    Instant updatedAt
) {}

public record PaperStructuredCardResponse(
    Long id,
    Long paperId,
    String researchProblem,
    String method,
    String experimentSetup,
    String datasets,
    String baselines,
    String results,
    String conclusions,
    String limitations,
    String recommendedQuestions,
    String status,
    String errorCode,
    String errorMessage,
    Instant generatedAt
) {}
```

## 关键 API 契约

| 端点 | 方法 | 行为 |
|---|---|---|
| `GET /api/v1/papers/{paperId}` | 改 | 在 `PaperDetailResponse` 增加 `card` 字段（nullable） |
| `POST /api/v1/internal/papers/{paperId}/structured-card` | 新 | AI 回调，Body `{ status, fields?, errorCode?, errorMessage? }`；校验错误码集合；按 paper_id UPSERT；返回 `{ saved: true }` |
| `POST /api/v1/internal/papers/{paperId}/structured-card/regenerate` | 新 | Root/User（owner）显式触发卡片重生成：写 PENDING + 入队 RabbitMQ（占位接口，本运行不实现 RabbitMQ 编排） |

> MVP 范围内：仅 AI 回调端点上线；显式 regenerate 留待 AI 模块接入后再实现。

## 触发与状态机

```
PDF 解析成功（PaperParseCallbackService.markSuccess）
  └─► ApplicationEventPublisher.publishEvent(PaperParsedEvent)
        └─► CardOrchestrationService.onPaperParsed
              ├─ 写 paper_structured_cards (paper_id, status='PENDING')（UPSERT，幂等）
              └─ 投递 RabbitMQ paperx.card.generate { paperId }（**本次运行延后**）
```

- 幂等保护：UPSERT by paper_id 唯一索引；同一 paper 重复触发不会产生重复行
- 状态语义：`PENDING` 之后仅有 `SUCCEEDED` / `FAILED`；不允许直接回到 `PENDING`（重生成路径使用显式 regenerate）

## 跨模块影响

- **DeletionService**：现有删除链路已通过 `FK ON DELETE CASCADE` 自动清理 `paper_structured_cards`；本次仅在新增 setUp / 验证用例中确认
- **GraphService**：暂不修改；GRAPH-INT-003 依赖本任务产物，留待后续任务
- **Frontend PaperDetail**：本次不修改；调用方读取 `card` 字段时按 nullable 处理

## 测试用例（沿用 TDD 编号风格）

| 编号 | 范围 | 类型 |
|---|---|---|
| CARD-UNIT-001 | Repository：按 paper_id UPSERT 单行，第二次写入覆盖 | Unit |
| CARD-UNIT-002 | Repository：返回最新状态行，paper 不存在时 empty | Unit |
| CARD-INT-001 | Service：解析回调事件触发后写入 PENDING；同 paper 二次触发幂等 | Integration |
| CARD-INT-002 | Service：AI 回调写入 SUCCEEDED + 9 字段，再次写入覆盖 | Integration |
| CARD-INT-003 | Service：AI 回调写入 FAILED + error_code/message 落库 | Integration |
| CARD-INT-004 | Service：删除论文后 paper_structured_cards 行随之消失（CASCADE） | Integration |
| CARD-API-001 | `GET /api/v1/papers/{paperId}` 返回 `card` 字段；未生成时为 null | API |
| CARD-API-002 | `POST /api/v1/internal/papers/{paperId}/structured-card` SUCCEEDED 路径 | API |
| CARD-API-003 | 内部回调 status=FAILED 时错误码不在白名单 → 400 | API |

## 提交策略

- 本次提交（Backend 切片）：migration + entity + repository + service + DTO + controller + 集成测试
- 后续提交（AI 切片）：card_generator + RabbitMQ + Backend 回调接收
- 后续提交（Frontend 切片）：PaperDetail 渲染 + FE-E2E-004 验收

## 风险与决策记录

- **决策**：9 个字段统一为 TEXT 而非 JSON 列。理由：MVP 阶段直接渲染原文，Front-end 无需结构化查询；后续若需 JSON 检索可平滑迁移至 JSON 列。
- **决策**：本次运行不实现 RabbitMQ 编排，仅保留 `CardOrchestrationService.onPaperParsed` 接口（包含 `TODO(ai-card-generator)` 注释，调用 noop publisher）。后续 AI 切片上线时直接替换 publisher。
- **风险**：解析成功率与卡片生成解耦 —— 即使卡片生成失败，论文仍可被检索/问答（不影响 MVP 既有功能）。仅在论文详情页显示失败提示。