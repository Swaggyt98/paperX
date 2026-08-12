# 删除权限与关联数据清理设计

日期：2026-08-12
状态：设计已确认，待实施

## 1. 背景

现有物理删除链已经覆盖 MySQL、MinIO、Milvus、图谱检查项和 QA 引用，但实现早于完整图谱模块，且 `retrieval_records` 使用 JSON 数组保存检索来源。当前代码因此存在以下缺口：

1. `DeletionService.deletePaper` 在读取已有删除任务和执行清理前没有校验论文所有者，批量删除可传入其他用户的论文 ID。
2. 批量删除逐项执行，没有全量权限预检；混合传入自有论文和他人论文时可能先产生部分删除副作用。
3. 删除任务状态接口没有校验任务发起人，会暴露目标 ID、对象键和组件状态。
4. `cleanupGraph` 仍是“成功的空操作”。论文删除只依赖部分外键级联，知识库级实体节点会阻止知识库物理删除或形成孤儿。
5. `retrieval_records.retrieved_paper_ids` 和 `retrieved_paragraph_ids` 没有外键，论文删除后仍保留失效检索来源。
6. 知识库删除为多个论文重复创建同类检查项，但检查更新只按组件取第一条，后续论文的检查项无法正确完成。
7. Milvus 消息包含 `jobId`，AI Worker 回调却只回传 `paperId`；知识库删除任务无法定位并完成其 Milvus 检查项。

本设计修复删除边界本身，不改变现有前端交互和五存储删除架构。

## 2. 目标

- 只有论文所有者可以发起论文删除，批量请求必须在任何副作用前完成全量权限预检。
- 只有删除任务发起人可以读取任务详情。
- 论文删除真实清理图谱论文节点、关联边和由此产生的孤儿实体节点。
- 知识库删除显式清理该库全部图谱边和节点，不能依赖占位逻辑或不完整的外键级联。
- 保留历史问答消息，但物理删除任何引用被删论文的整条检索快照。
- 删除检查项按具体目标独立更新，知识库多论文删除和 Milvus 回调能正确收敛任务状态。
- 保持删除操作幂等，并保持现有 API 成功响应字段兼容。

## 3. 非目标

- 不把模块化单体拆成微服务。
- 不修改图谱生成算法、问答内容或历史消息正文。
- 不重写 `retrieval_records` JSON 数组；命中被删论文时删除整条快照。
- 不新增数据库迁移或把检索来源规范化为关联表。
- 不把 MySQL、MinIO、RabbitMQ 和 Milvus 包装为分布式事务。
- 不在本次变更中增加删除失败重试调度器或管理端补偿页面。

## 4. 方案比较

### 4.1 仅修直接三处缺口

在单论文入口增加所有者判断，把图谱空操作替换为 `deleteByPaperId`，再删除检索记录。改动最少，但混合批量请求仍可能部分删除，任务详情仍越权，知识库实体节点和多检查项/Milvus 回调仍无法正确收敛。

### 4.2 删除边界整体加固（采用）

在副作用前统一预检批量目标；将任务查询绑定发起人；复用 `GraphRepository` 做论文级和知识库级清理；按组件与目标键更新检查；让 Milvus 回调携带 `jobId`。该方案覆盖现有架构中的确定性缺陷，不改变存储模型。

### 4.3 重建删除与检索数据模型

新增删除目标明细表、规范化检索来源关联表，并调整外键级联。长期更强，但迁移、兼容和回填成本明显超过本次 P0 修复范围。

## 5. 权限与 API 契约

### 5.1 单论文与批量删除

`POST /api/v1/papers/batch-delete` 保持请求与成功响应不变：

```json
{
  "paperIds": [4001, 4002]
}
```

```json
{
  "deletionJobIds": [101, 102],
  "deleted": 2
}
```

删除服务先解析当前用户，再一次性读取所有仍存在的论文目标。只要任一存在论文的 `owner_id` 不等于当前用户，整个请求返回 HTTP 403：

```json
{
  "code": "PAPER_FORBIDDEN",
  "message": "Paper does not belong to the current user."
}
```

预检失败前不得创建删除任务、删除 MySQL 行、删除 MinIO 对象或发布 RabbitMQ 消息。不存在的论文继续使用现有幂等语义：优先返回当前用户针对该目标的已有任务；没有已有任务时创建合成完成任务。

已有任务查询必须带 `requested_by` 条件，不能把其他用户对同一目标的任务作为幂等结果返回。

### 5.2 删除任务查询

`GET /api/v1/deletion-jobs/{jobId}` 在返回详情前解析当前用户，并校验 `deletion_jobs.requested_by`。非发起人返回 HTTP 403：

```json
{
  "code": "DELETION_FORBIDDEN",
  "message": "Deletion job does not belong to the current user."
}
```

不存在的任务保持 HTTP 404。

### 5.3 Milvus 内部回调

RabbitMQ 消息继续使用 `{paperId, jobId}`。AI Worker 成功删除 Milvus 数据后，把两者都回传：

```text
DELETE /api/v1/internal/papers/{paperId}/milvus-delete?jobId={jobId}
```

后端仅更新该 `jobId` 下目标键为 `paper:{paperId}` 的 Milvus 检查项。重复回调保持幂等。

## 6. 删除流程

### 6.1 批量预检

1. 根据用户名读取当前用户。
2. 对请求中的论文 ID 去重并保持首次出现顺序。
3. 批量读取仍存在论文的 `paperId`、`knowledgeBaseId`、`ownerId` 和 `objectKey`。
4. 如有任一论文属于其他用户，立即抛出 `PaperForbiddenException`，不执行后续步骤。
5. 全部通过后，逐项进入幂等删除流程并收集任务 ID。

单论文删除调用相同的目标解析和所有权规则，避免两套授权逻辑漂移。

### 6.2 论文同步清理

对每篇存在的论文创建四个检查项：MYSQL、MINIO、MILVUS、GRAPH。每个检查项使用明确目标键；查找和更新必须同时匹配 `jobId + component + targetKey`。

同步步骤如下：

1. 图谱清理：删除 `paper_id = :paperId` 的论文节点，外键级联删除相关边；再删除同一知识库内没有任何入边或出边、且 `paper_id is null` 的孤儿实体节点。
2. MySQL 清理：先删除 `retrieved_paper_ids` 包含该论文 ID 的整条 `retrieval_records`，再删除 QA 引用、结构化卡片、段落、解析任务和论文行。
3. MinIO 清理：删除原始对象。
4. 发布 Milvus 删除消息；Milvus 检查项保持未完成，等待带 `jobId` 的回调。

图谱、MySQL 和 MinIO 各自保持现有失败记录语义：成功时标记对应具体检查项完成，失败时记录错误并将任务置为 `PARTIAL`。操作必须可重复执行。

### 6.3 检索快照规则

产品决策如下：

- 保留 `qa_sessions`、`qa_messages` 和消息正文。
- `qa_citations` 继续随论文/段落删除。
- 只要一条 `retrieval_records.retrieved_paper_ids` 包含被删论文，即物理删除整条记录；即使该快照同时包含未删除论文，也不重写 JSON。
- 删除发生在论文段落删除之前，便于测试和审计清理顺序。

MySQL 实现使用 JSON 精确包含判断，不能使用字符串 `LIKE`，避免论文 ID 前后缀误匹配。

### 6.4 知识库删除

知识库入口保留现有所有权校验。删除服务为每篇论文执行上述清理，并额外记录一个目标键为 `knowledge-base:{kbId}` 的 GRAPH 检查项。

所有论文同步清理后，显式按 `kb_id` 先删除 `graph_edges`，再删除 `graph_nodes`，最后删除 QA 会话和知识库行。这样即使知识库只有实体节点、没有论文节点，仍能完成物理删除。

每篇论文的检查项独立匹配具体目标键；Milvus Worker 使用消息中的 `jobId` 回调。最后一项检查完成后，知识库删除任务从 `RUNNING` 收敛为 `COMPLETED`。

## 7. 代码边界

- `paper/PaperService`：批量入口委托删除服务统一预检与执行，不自行复制所有权规则。
- `deletion/DeletionService`：编排权限预检、幂等任务、五存储清理和状态收敛。
- `deletion/DeletionRepository`：提供按发起人查任务、按组件与目标键查检查项的精确查询。
- `deletion/DeletionController`：校验删除任务发起人。
- `graph/GraphRepository`：提供论文节点、知识库图谱和孤儿实体节点的物理删除操作。
- `paper/PaperRepository`：批量返回删除所需的论文访问元数据。
- `ai-service/deletion` 与 `core/backend_client`：把 `jobId` 从消息透传到回调。
- `common/GlobalExceptionHandler`：稳定映射 `PAPER_FORBIDDEN` 和 `DELETION_FORBIDDEN`。

不新增顶层目录、服务或依赖。

## 8. 测试策略

实施严格遵循先红后绿：

1. 删除服务测试：他人论文返回 403 对应异常，且无任务、数据库、MinIO、RabbitMQ 副作用。
2. 批量 API 测试：自有论文与他人论文混合时整批拒绝，自有论文仍存在。
3. 删除任务 API 测试：非发起人不能读取任务详情。
4. `DEL-INT-001` 扩展：单论文删除同时清理命中该论文的检索快照，保留无关快照和 QA 消息。
5. `DEL-INT-004`：插入真实 PAPER/实体节点和边，删除论文后断言论文节点、相关边和孤儿实体节点消失，共享且仍有关联的实体节点保留。
6. `DEL-INT-005`：知识库存在无论文关联的实体节点时，删除后图谱边、节点和知识库均为零。
7. 多论文知识库删除：每个组件检查项按目标键独立完成，不再重复更新第一条。
8. Backend 回调测试：`jobId + paperId` 只完成精确 Milvus 检查项，最后一项完成时任务状态正确。
9. AI Worker/Backend client 测试：回调 URL 或参数包含消息中的 `jobId`。
10. 运行 Backend、AI 服务定向测试与全量回归；前端无代码改动时运行前端既有基线，确认 API 兼容。

## 9. 验收标准

- 无法通过单篇、批量或删除任务接口跨用户删除或读取数据。
- 混合越权批量请求没有部分成功或外部副作用。
- 删除论文后，MySQL 业务行、检索快照、MinIO 对象、Milvus 数据、图谱节点/边和 QA 引用均按契约清理。
- 删除知识库后，不存在该 `kb_id` 的图谱节点或边，知识库行可物理删除。
- 多论文知识库任务中的每个检查项均对应正确目标；Milvus 回调后任务可收敛。
- 对应新增测试、Backend 全量测试、AI 全量测试和前端基线全部通过后，才可在 `AGENTS.md` 开发进度中标记为已完成。

## 10. 风险与约束

- 检索快照整条删除会同时移除其中未删除论文的检索审计信息；这是已确认的 MVP 取舍，历史问答正文仍保留。
- 外部存储操作不是分布式事务；失败继续通过 `deletion_checks` 暴露为 `PARTIAL`，本次不增加自动补偿。
- JSON 精确匹配必须在真实 MySQL 测试库验证，避免把数值 ID 当字符串匹配。
- 当前工作区有与本任务无关的前端未跟踪文件和测试产物；实施与提交不得包含这些文件。
