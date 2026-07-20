# PaperX RAG 数据层设计

日期：2026-07-20

## 背景

PaperX 已完成 PDF 上传、异步解析、解析结果回调和 `paper_paragraphs` 入库。当前缺少从段落到向量检索的链路：`main/ai-service/app/embedding` 与 `retrieval` 仍为空模块，Milvus 仅由 Docker Compose 启动，尚未写入或查询业务向量。

本阶段建立 RAG 的数据底座，使新解析成功的论文能够自动进入 Milvus，并允许按知识库执行最小语义检索。设计对应 TDD 中的：

- `EMB-UNIT-001`：`EmbeddingProvider` 可替换。
- `EMB-UNIT-002`：向量维度校验。
- `EMB-INT-001`：段落 chunk 写入 Milvus。
- `EMB-INT-002`：向量元数据可回溯到论文、段落和页码。

## 目标与范围

本阶段交付：

1. 解析成功后异步触发 Embedding 任务。
2. 使用本地 `BAAI/bge-small-zh-v1.5` 生成 512 维向量。
3. 使用段落边界优先的混合切块策略。
4. 将 chunk、向量和引用元数据写入 Milvus。
5. 提供按知识库过滤的最小语义检索接口。
6. 独立记录解析状态与向量索引状态。

本阶段不实现：

- LLM 回答生成、LangGraph Agent 和问答会话。
- 重排序、混合检索和内置知识库兜底。
- 前端问答页面和索引失败重试按钮。
- 自动重试、死信队列和事务 Outbox。
- Embedding 模型在线切换和索引重建，对应 `EMB-INT-003` 的内容后续实现。
- 历史已解析论文的自动回填；本阶段只自动索引设计上线后新完成解析的论文。

## 方案选择

采用独立 RabbitMQ Embedding 任务，而不是在解析 worker 中串行执行，也不由 Java 后端同步调用 AI 服务。

原因：

- 解析成功和向量化成功是两个独立状态，不能因 Milvus 或模型失败而抹掉已保存的解析结果。
- Embedding 可以独立消费、观测和重新投递。
- Backend 先保存段落，Embedding worker 随后才能获得 MySQL 生成的 `paragraph_id`，满足引用回溯要求。
- 继续复用项目已有 RabbitMQ 模式，不引入任务平台或新服务。

## 架构与职责

完整数据流：

```text
PDF 解析成功
  -> Backend 在事务中保存 paper_paragraphs
  -> Backend 将 embedding_status 设为 PENDING
  -> 事务提交后发布 paper.embedding.requested
  -> Embedding worker 获取带数据库 ID 的段落
  -> 同页内执行段落边界优先切块
  -> BGE 生成并校验 512 维向量
  -> Milvus 按 paper_id 清理残留并写入完整新数据
  -> Backend 收到成功或失败状态回写
  -> Retrieval 按 knowledge_base_id 执行语义检索
```

### Backend `paper` 模块

负责：

- 保存解析回调中的段落。
- 维护论文的 Embedding 状态。
- 在解析事务成功提交后发布 Embedding 消息。
- 提供 AI 服务读取段落和回写索引状态的内部接口。

不负责：

- 文本切块。
- 模型加载和向量生成。
- Milvus collection 管理和检索。

### AI `embedding` 模块

负责：

- 获取论文段落。
- 按确定规则生成 chunk。
- 通过 `EmbeddingProvider` 生成向量。
- 校验向量维度。
- 写入并清理 Milvus 中的论文向量。

### AI `retrieval` 模块

负责：

- 将查询文本转换为向量。
- 强制按 `knowledge_base_id` 过滤。
- 返回按余弦相似度排序的 chunk 与引用元数据。

不负责用户鉴权、会话保存、答案生成和引用落库。后续 QA 后端负责用户权限和会话，Agent 负责使用检索结果生成答案。

## 消息与内部接口

### RabbitMQ

新增持久化队列和路由：

- exchange：`paperx.paper.embedding`
- queue：`paperx.ai.embedding`
- routing key：`paper.embedding.requested`

消息仅携带定位信息，不携带整篇论文文本：

```json
{
  "paperId": 3015,
  "knowledgeBaseId": 42,
  "embeddingVersion": "bge-small-zh-v1.5-v1"
}
```

### Backend 内部接口

`GET /api/v1/internal/papers/{paperId}/paragraphs`

返回 `paperId`、`knowledgeBaseId` 和按页码、段落序号排序的段落：

```json
{
  "paperId": 3015,
  "knowledgeBaseId": 42,
  "paragraphs": [
    {
      "id": 9001,
      "pageNo": 1,
      "paragraphIndex": 0,
      "text": "..."
    }
  ]
}
```

`POST /api/v1/internal/papers/{paperId}/embedding-status`

请求状态为 `PROCESSING`、`SUCCEEDED` 或 `FAILED`。失败时同时携带稳定错误码和错误消息。

所有 `/api/v1/internal/**` 请求使用配置项提供的共享服务令牌。现有解析回调也统一携带该令牌，避免新增一个未受保护的论文全文接口。

### AI 检索接口

`POST /api/v1/retrieval/search`

请求：

```json
{
  "knowledgeBaseId": 42,
  "query": "论文使用了什么实验数据集？",
  "topK": 5
}
```

响应结果包含：

- `chunkId`
- `text`
- `score`
- `paperId`
- `paragraphId`
- `paragraphIds`
- `pageNo`

该接口属于内部 AI 能力，不直接承担用户鉴权。当前阶段使用服务令牌调用，后续由 QA 后端在完成知识库所有权校验后调用。

## 切块设计

切块以页和原始段落为边界：

1. 标准化空白，但不改变文本内容顺序。
2. 不跨页合并段落。
3. 相邻短段落按顺序合并，目标大小约 384 tokens，硬上限 480 tokens。
4. 单个段落超过硬上限时，优先按句号、问号、感叹号等句子边界拆分。
5. 句子仍超过硬上限时才使用 token 窗口，并保留约 40 tokens 重叠。
6. 每个 chunk 保存涉及的全部 `paragraph_ids`；`paragraph_id` 取第一个来源段落，作为主引用段落。
7. chunk 不跨页，因此 `page_no` 始终唯一且可直接用于 PDF 定位。

chunk ID 使用确定性格式：

```text
paper-{paperId}-v1-chunk-{chunkIndex}
```

相同论文和切块版本重复执行时产生相同 ID，支持幂等重投。

现有 `paper_paragraphs.chunk_id` 保持可空，本阶段不将其作为真实映射来源。混合切块存在多对一和一对多关系，单个字段无法完整表达；Milvus 中的 `paragraph_id` 与 `paragraph_ids` 是当前检索回溯来源。只有后续引用业务确实需要在 MySQL 查询完整 chunk 映射时，才新增关系表。

## EmbeddingProvider

`EmbeddingProvider` 对调用方暴露稳定的文档和查询向量生成能力，并提供当前模型标识、向量维度和 token 计数能力。首个真实实现使用 `sentence-transformers` 加载：

```text
BAAI/bge-small-zh-v1.5
```

默认维度为 512。模型路径允许通过环境变量覆盖，以便后续使用本地缓存目录；首版不实现多个真实 provider 的运行时热切换。

测试使用两个轻量 mock provider 证明调用接口可替换，不在自动化单元测试中下载真实模型。真实 BGE 模型在本地链路测试时加载。

## Milvus 设计

collection 名称：

```text
paper_chunks_bge_small_zh_v1_5_v1
```

字段：

| 字段 | 类型与用途 |
|---|---|
| `chunk_id` | VARCHAR 主键，确定性 chunk ID |
| `knowledge_base_id` | INT64，知识库过滤条件 |
| `paper_id` | INT64，论文回溯和删除条件 |
| `paragraph_id` | INT64，主引用段落 |
| `paragraph_ids` | JSON，全部来源段落 ID |
| `page_no` | INT64，PDF 页码 |
| `chunk_index` | INT64，论文内顺序 |
| `text` | VARCHAR，chunk 原文 |
| `embedding_model` | VARCHAR，模型与版本标识 |
| `embedding` | FLOAT_VECTOR，512 维向量 |

检索使用 COSINE 相似度。默认 `topK=5`，查询表达式必须包含 `knowledge_base_id`。本阶段不跨知识库检索，也不进行重排序。

## 状态与错误处理

在 `papers` 增加：

- `embedding_status`：`NOT_STARTED`、`PENDING`、`PROCESSING`、`SUCCEEDED`、`FAILED`。
- `embedding_error_code`。
- `embedding_error_message`。
- `indexed_at`。

状态规则：

- 历史数据迁移后默认为 `NOT_STARTED`。
- 新论文解析成功并保存段落后设为 `PENDING`。
- worker 开始执行时回写 `PROCESSING`。
- Milvus 完整写入后回写 `SUCCEEDED` 和 `indexed_at`。
- 任一步骤失败时回写 `FAILED`，但 `papers.status` 保持 `PARSED`。

稳定错误码：

- `EMB_DIMENSION_MISMATCH`
- `EMB_MODEL_FAILED`
- `EMB_MILVUS_FAILED`
- `EMB_SOURCE_NOT_FOUND`
- `EMB_PUBLISH_FAILED`（Backend 无法发布 Embedding 消息时记录）

写入前先在内存中完成全部切块和向量维度校验。写入 Milvus 时按 `paper_id` 清理旧数据后批量插入；插入失败时尽力再次清理该论文向量，避免检索到半份数据。随后回写失败状态并确认消息，防止无延迟重投形成死循环。

若解析事务提交后的 RabbitMQ 发布失败，Backend 在独立事务中将索引状态记为 `FAILED/EMB_PUBLISH_FAILED`，避免论文无提示地永久停留在 `PENDING`。内部接口共享令牌不提供代码内默认值，Backend 与 AI 服务缺少 `PAPERX_INTERNAL_TOKEN` 时必须拒绝启动或首次构造运行配置。

自动重试不在本阶段范围。由于 chunk ID 确定且按 `paper_id` 替换，同一消息可由运维或后续重试入口安全地重新投递。

MVP 的 Embedding 队列使用 `x-single-active-consumer=true` 且 worker `prefetch_count=1`，确保重复任务串行执行，避免“按论文删除再插入”在多 worker 并发时互相清理。该约束允许备用消费者自动接管，但会限制索引吞吐；后续需要水平扩展时，再引入按论文分区或 attempt/version 隔离。

## 配置与依赖

AI 服务新增配置：

- `MILVUS_HOST=localhost`
- `MILVUS_PORT=19530`
- `MILVUS_COLLECTION=paper_chunks_bge_small_zh_v1_5_v1`
- `EMBEDDING_MODEL=BAAI/bge-small-zh-v1.5`
- `EMBEDDING_DIMENSION=512`
- `PAPERX_INTERNAL_TOKEN=<local-development-token>`

Python 新增必要依赖：

- `sentence-transformers`
- `pymilvus`

不增加额外 RAG 框架。LangChain 和 LangGraph 留到问答与 Agent 阶段使用。

## 测试设计

### 单元测试

- `EMB-UNIT-001`：两个 mock `EmbeddingProvider` 可互换，调用方无需变化。
- `EMB-UNIT-002`：provider 返回非 512 维向量时抛出 `EMB_DIMENSION_MISMATCH`，且 Milvus 未被调用。
- 切块测试：短段落合并、长段落拆分、不跨页、顺序稳定、来源段落 ID 不丢失。
- 消息解码测试：`paper.embedding.requested` 正确转换为 worker 输入。
- 检索测试：查询必须包含知识库过滤条件，结果按分数排序。

### 集成测试

- `EMB-INT-001`：对真实 Milvus 使用确定性测试向量写入 chunk，collection 中存在对应记录。
- `EMB-INT-002`：读取已写入记录，确认包含 `paper_id`、`paragraph_id` 和 `page_no`。
- 知识库隔离：两个知识库存在相似文本时，只返回请求知识库的数据。
- 幂等重投：同一论文任务执行两次后不产生重复 chunk。
- 失败清理：模拟批量写入失败后，该论文不存在可检索的残留向量，并回写 `FAILED`。
- Backend 回归：解析回调仍保存段落，成功提交后才发布 Embedding 消息。

Milvus 集成测试使用 Docker Compose 中的真实 Milvus；EmbeddingProvider 使用固定测试向量，避免自动测试依赖模型下载和网络。

### 人工验收

1. 启动 MySQL、RabbitMQ、MinIO 和 Milvus。
2. 启动 Backend、解析 worker 和 Embedding worker。
3. 上传一篇包含可提问文本的 PDF。
4. 确认论文 `status=PARSED`，随后 `embedding_status=SUCCEEDED`。
5. 调用检索接口询问论文中明确出现的问题。
6. 确认结果包含相关文本、论文 ID、段落 ID、页码和相似度。

## 验收标准

本阶段完成必须满足：

- 新解析成功的论文自动触发独立 Embedding 任务。
- BGE 生成的向量通过 512 维校验并写入 Milvus。
- Milvus 记录可回溯到知识库、论文、段落和页码。
- 相同任务重复执行不会产生重复向量。
- 检索严格限制在指定知识库内。
- Embedding 失败不改变论文已经解析成功的事实。
- `EMB-UNIT-001`、`EMB-UNIT-002`、`EMB-INT-001`、`EMB-INT-002` 及相关回归测试通过。
