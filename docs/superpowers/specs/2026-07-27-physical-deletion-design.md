# PaperX 物理删除链设计与计划（deletion 模块）

日期：2026-07-27

## 背景

当前前端的"删除论文 / 删除知识库"按钮触发后端同步顺序 DDL，**不算物理删除**：

| 存储 | 当前清理 | 备注 |
|---|---|---|
| `knowledge_bases` / `papers` / `paper_paragraphs` / `paper_parse_tasks` / `qa_sessions` | ✅ | KnowledgeBaseService.delete + PaperService.batchDelete |
| `qa_messages` / `qa_citations` / `retrieval_records` / `paper_structured_cards` | ❌ | 留孤儿引用 |
| MinIO PDF object | ❌ | **永久残留** |
| Milvus chunks | ❌ | **永久残留** |
| 图谱 `graph_nodes` / `graph_edges` | ❌ | 表不存在（占位） |
| `@Transactional` 事务边界 | ❌ | 任何步骤失败会数据不一致 |
| 任务追踪 `deletion_jobs` / `deletion_checks` | ❌ | TDD §6.4 设计但未实现 |

TDD §12.3 MVP 退出条件明确要求："删除论文和知识库后，MySQL、MinIO、Milvus、图谱和问答关联数据通过删除检查。"**当前不达标**。

## 目标

1. 删除论文 / 知识库时，**跨 5 个存储**完整清理：MySQL（论文 + 段落 + 卡片 + 引用 + 消息 + 会话 + 检索记录）、MinIO（PDF object）、Milvus（向量 chunk）、图谱（节点 + 边，预留）、QA 关联
2. 删除过程**任务化追踪**（`deletion_jobs` + `deletion_checks` 表），异步执行，最终可验证
3. **幂等**：同一论文重复删除返回已删除或无操作成功（DEL-UNIT-001）
4. **API 契约**：删除立即返回 `deletionJobId`，前端轮询 `GET /api/v1/deletion-jobs/{id}` 查看各组件清理状态（DEL-API-001）

## 非目标

- 不做删除前的快照 / 备份恢复（PRD §25 用户倾向"完全删除"）
- 不做 DEL-INT-006（用户数据不进入训练集，与本次删除无关）
- 不实现图谱模块（graph_nodes/edges 表仍不存在；本次只**预留** SQL 清理代码，将来图谱模块落地即可生效）
- 不引入新的重试框架；partial 状态时由人工重新触发删除

## 数据模型

### Flyway V13 migration

```sql
CREATE TABLE deletion_jobs (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  target_type VARCHAR(20) NOT NULL,             -- 'PAPER' | 'KNOWLEDGE_BASE'
  target_id BIGINT NOT NULL,
  status VARCHAR(20) NOT NULL,                 -- 'PENDING' | 'RUNNING' | 'COMPLETED' | 'FAILED' | 'PARTIAL'
  requested_by BIGINT NOT NULL,                -- users.id
  started_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  finished_at TIMESTAMP NULL,
  CONSTRAINT fk_deletion_jobs_user FOREIGN KEY (requested_by) REFERENCES users(id)
);

CREATE TABLE deletion_checks (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  job_id BIGINT NOT NULL,
  component VARCHAR(20) NOT NULL,              -- 'MYSQL' | 'MINIO' | 'MILVUS' | 'GRAPH'
  target_key VARCHAR(500) NOT NULL,            -- e.g. paper_id or object_key
  deleted BOOLEAN NOT NULL DEFAULT FALSE,
  checked_at TIMESTAMP NULL,
  error_message VARCHAR(1000) NULL,
  CONSTRAINT fk_deletion_checks_job FOREIGN KEY (job_id) REFERENCES deletion_jobs(id) ON DELETE CASCADE,
  INDEX idx_deletion_checks_job (job_id)
);
```

### Java records

```java
public record DeletionJob(
    Long id, String targetType, Long targetId, String status,
    Long requestedBy, Instant startedAt, Instant finishedAt
) {}

public record DeletionCheck(
    Long id, Long jobId, String component, String targetKey,
    Boolean deleted, Instant checkedAt, String errorMessage
) {}

public record DeletionJobResponse(
    Long id, String targetType, Long targetId, String status,
    Instant startedAt, Instant finishedAt, List<DeletionCheck> checks
) {}
```

## 关键 API 契约

| 端点 | 方法 | 行为 |
|---|---|---|
| `DELETE /api/v1/knowledge-bases/{id}` | 改 | 触发 KB 删除，返回 `deletionJobId` |
| `DELETE /api/v1/papers/{paperId}` | 改 | 触发论文删除，返回 `deletionJobId` |
| `POST /api/v1/papers/batch-delete` | 改 | 触发批量删除，返回 `deletionJobIds[]` |
| `GET /api/v1/deletion-jobs/{jobId}` | 改 | 返回 DeletionJobResponse（含 checks） |
| `GET /api/v1/papers/{paperId}/milvus-delete` | 改 | AI 内部回调：标记 paper_id 在 Milvus 删除完成 |
| `DELETE /api/v1/internal/papers/{paperId}/milvus` | 改 | AI Worker 同步调后端标记 deletion_checks[MILVUS] 完成 |

注：RabbitMQ 是 AI Worker 主动消费的链路；Backend 不调 AI HTTP；AI Worker 处理完调 Backend 内部 API 报告完成。

## 异步执行模型

```
用户 API (DELETE /papers/123)
  → DeletionService.deletePaper(userId, paperId)
    → 幂等检查（paper 已在删中或已删 → 返回已有 jobId）
    → 创建 DeletionJob(target_type=PAPER, status=RUNNING)
    → 创建 4 个 DeletionCheck（MYSQL/MINIO/MILVUS/GRAPH）
    → 同步执行 MySQL 删除 + 标记 deleted=true
    → 同步执行 MinIO 删除 + 标记 deleted=true
    → 发 RabbitMQ PaperDeleteTaskMessage → AI Worker 删 Milvus
    → 同步执行图谱 SQL（预留，无图谱数据时不报错）
    → 返回 jobId
  → AI Worker 异步：
    → MilvusEmbeddingStore.delete_paper(paperId)
    → 调 Backend GET /internal/papers/{paperId}/milvus-delete 标记 checks[MILVUS]=true
  → DeletionService 监听回调（或轮询），全部 checks deleted=true → 更新 job.status=COMPLETED
```

KB 删除：同流程，但 target_type=KNOWLEDGE_BASE + 遍历 owner 拥有的 papers → 每个 paper 创建子 job（也可用单一 job，checks 含 paper_id）。

**简化**：KB 删除用单一 job，paper_id 列在 check.target_key；删除每个 paper 的 MySQL/MinIO/Milvus/图谱时记录一条 check。这样追踪更简单。

## 同步删除的 MySQL 表

```sql
-- 单论文
DELETE FROM qa_citations WHERE paper_id IN (?);
DELETE FROM retrieval_records WHERE paper_id IN (?);
DELETE FROM qa_messages WHERE session_id IN (SELECT id FROM qa_sessions WHERE id IN (SELECT DISTINCT session_id FROM qa_messages WHERE ... ?));  -- 简化：见 Implementation Notes
DELETE FROM paper_structured_cards WHERE paper_id IN (?);
DELETE FROM paper_paragraphs WHERE paper_id IN (?);
DELETE FROM paper_parse_tasks WHERE paper_id IN (?);
DELETE FROM papers WHERE id IN (?) AND owner_id = ?;

-- KB 删除：先找所有论文 → 上述 + qa_sessions + knowledge_bases
```

> Implementation Notes: `qa_messages.session_id → qa_sessions.knowledge_base_id` 需要级联；FK 已设置 CASCADE 时可省略。当前未确认，需在 implementation 阶段验证。

## 关键决策

| 决策点 | 选择 | 理由 |
|---|---|---|
| 删除同步 vs 异步边界 | MySQL+MinIO+图谱同步；Milvus 异步 | Java 端直接调；Python 端跨进程 |
| 任务追踪方式 | DeletionJob + 4 个 DeletionCheck | TDD §6.4 设计 |
| RabbitMQ 新增 | `paperx.paper.delete` exchange + `paperx.ai.delete` queue | 复用现有 RabbitMQ 模式 |
| 异步执行框架 | Spring `@Async` + RabbitMQ 混合 | 删除 API 同步发消息，AI Worker 异步消费 |
| 删除幂等策略 | 删除前查询 paper/kb 状态，已删/正在删直接返回已有 jobId | DEL-UNIT-001 |
| 图谱缺失处理 | 预留 SQL 清理代码 + 异常降级 | 不阻塞本次落地 |
| 失败状态保留 | PARTIAL：部分 check failed，可查错误信息；不自动重试 | 简单可控 |

## 测试用例

| 编号 | 描述 | 验收 |
|---|---|---|
| `DEL-INT-001` | 删除论文清理 MySQL | papers/paragraphs/cards/citations 清理 |
| `DEL-INT-002` | 删除论文清理 MinIO | MinIO object 不存在 |
| `DEL-INT-003` | 删除论文清理 Milvus | Milvus 中 paper_id 无结果 |
| `DEL-INT-004` | 删除论文清理图谱（占位） | 无图谱数据时返回 COMPLETED 不报错 |
| `DEL-INT-005` | 删除知识库清理全部论文 | 所有论文相关资源清理 |
| `DEL-API-001` | 删除任务可查询 | GET 返回各 check 状态 |
| `DEL-UNIT-001` | 删除幂等 | 同一论文重复删除返回已删除或无操作成功 |
| `DEL-INT-006` | 用户数据不进入训练集 | **本次不做** |

## 文件结构

### 新建

- `main/backend/src/main/resources/db/migration/V13__deletion_jobs.sql`
- `main/backend/src/main/java/com/paperx/deletion/DeletionJob.java`
- `main/backend/src/main/java/com/paperx/deletion/DeletionCheck.java`
- `main/backend/src/main/java/com/paperx/deletion/DeletionJobResponse.java`
- `main/backend/src/main/java/com/paperx/deletion/DeletionRepository.java`
- `main/backend/src/main/java/com/paperx/deletion/DeletionService.java`
- `main/backend/src/main/java/com/paperx/deletion/DeletionController.java`
- `main/backend/src/main/java/com/paperx/deletion/DeletionStatus.java`
- `main/backend/src/main/java/com/paperx/deletion/DeletionComponent.java`
- `main/backend/src/main/java/com/paperx/deletion/DeletionPublisher.java`（RabbitMQ 发布）
- `main/backend/src/main/java/com/paperx/deletion/PaperDeleteTaskMessage.java`
- `main/backend/src/main/java/com/paperx/deletion/PaperDeleteCallbackController.java`（AI Worker 回调）
- `main/backend/src/test/java/com/paperx/deletion/DeletionApiTest.java`
- `main/backend/src/test/java/com/paperx/deletion/DeletionUnitTest.java`

### 修改

- `main/backend/src/main/java/com/paperx/paper/PaperObjectStorage.java`（加 `remove`）
- `main/backend/src/main/java/com/paperx/paper/MinioPaperObjectStorage.java`（实现 `remove`）
- `main/backend/src/main/java/com/paperx/knowledgebase/KnowledgeBaseService.java`（改为创建 job 异步删）
- `main/backend/src/main/java/com/paperx/knowledgebase/KnowledgeBaseRepository.java`（抽出 sync 部分）
- `main/backend/src/main/java/com/paperx/paper/PaperService.java`（改为创建 job 异步删）
- `main/backend/src/main/java/com/paperx/paper/PaperRepository.java`（抽出 sync 部分）
- `main/backend/src/main/java/com/paperx/config/RabbitConfig.java`（新增 delete exchange + queue）
- `main/ai-service/app/embedding/worker.py`（处理 PaperDeleteTaskMessage）
- `main/ai-service/app/embedding/store.py`（`delete_paper` 已实现，无需改）
- `main/ai-service/app/api/dependencies.py` 或新文件（HTTP 客户端调 Backend 回调）
- `docs/PRD/科研助手 AI Agent 产品需求文档 PRD v0.1.pdf`（**不更新**，PRD 不动）

### 不变

- 前端 KnowledgeBaseWorkspace / Paper 删除按钮（调用现有 API 即可，等价升级）
- `qa_messages` 表结构（FK 级联）
- `paper_structured_cards` 表结构
- `retrieval_records` 表结构

## 风险

| 风险 | 缓解 |
|---|---|
| RabbitMQ AI Worker 不在跑 → 异步 Milvus 删除卡住 | DeletionJob 标 RUNNING，PARTIAL 状态；重启 Worker 后重新触发；前端轮询看进度 |
| MinIO 删除失败 → paper object 残留 | DeletionCheck[MILVUS] error_message 记录；下次重试时幂等删除（不存在也不报错） |
| Milvus 不存在该 paper_id | `delete_paper` 返回 0；视为成功（幂等） |
| 图谱模块未来落地，但当前 SQL 不生效 | 预留代码逻辑：尝试删除，无表则 catch SQLException → log + 标 deleted=true |
| 同步删除时多步骤失败（无 @Transactional 事务边界） | 用 `jdbcTemplate.batchUpdate` 顺序执行 + 每步异常记录；不阻塞后续步骤；最终检查 job.status=PARTIAL |
| AI Worker 删除 Milvus 后回调 Backend 网络失败 | DeletionCheck[MILVUS] 留 deleted=false；提供手动重试 API（PUT /deletion-jobs/{id}/retry）—— 但 MVP 不做重试，留 partial 状态由用户重发删除 |
| 并发删除同一论文 | 第二次 DELETE 调用先查 job，若 RUNNING/PENDING → 返回已有 jobId；若 COMPLETED → 直接返回（幂等） |

## 实施阶段

| 阶段 | 内容 |
|---|---|
| 1 | Flyway V13 创建表 + Java records/repos |
| 2 | PaperObjectStorage.remove + MinIO 实现 |
| 3 | DeletionService 同步部分（MySQL + MinIO）+ paper + kb 删除重构 |
| 4 | RabbitMQ 删除 exchange/queue + AI Worker 处理 PaperDeleteTaskMessage + Backend 回调 |
| 5 | DeletionController GET API + DEL-API-001 测试 |
| 6 | 集成测试 DEL-INT-001~005 + 幂等测试 |