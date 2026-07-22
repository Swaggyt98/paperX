# PaperX QA/Agent 问答 MVP 设计

日期：2026-07-20

## 背景

PaperX 已完成 PDF 上传与解析、段落入库、Embedding Worker、Milvus 向量写入，以及按个人知识库过滤的语义检索。当前 `main/ai-service/app/agent` 尚未实现，Java Backend 也只有空的 `qa` 与 `citation` 模块，前端知识库工作台仍显示“问答未接入”。

本阶段在现有 RAG 数据层上建立可使用、可持久化、可评测的个人知识库问答闭环。设计以 PRD 与 TDD 为准，重点对应：

- `QA-API-001`：创建问答会话。
- `QA-API-002`：知识库内问答成功。
- `QA-API-003`：证据不足拒答。
- `QA-API-004`：回答模式生效。
- `QA-UNIT-001`：LangGraph 状态机包含 `retrieve`、`judge`、`answer/refuse`、`cite`。
- `QA-EVAL-001/002/003`：回答结构、冲突处理与推断标注。
- `QA-E2E-001`、`FE-E2E-005/006`：聊天、回答模式与历史问答。
- `CITE-API-001`、`CITE-UNIT-001`、`CITE-INT-001`、`FE-UNIT-001`：引用详情、约束、关联和展示。

## 已确认范围

本阶段交付：

1. 用户在自己拥有的知识库中创建、查看和恢复问答会话。
2. 用户以七种回答模式之一提交问题，并同步获得完整回答或明确拒答。
3. Python AI 服务使用 LangGraph 编排检索、证据判断、回答或拒答、引用映射和输出校验。
4. 回答只使用当前个人知识库的 Milvus 检索结果。
5. Java Backend 保存用户消息、助手消息、检索记录和段落级引用。
6. 回答展示证据充分度、相关论文、引用、不确定性、建议补充阅读和未找到证据的部分。
7. 前端提供独立问答工作区、历史会话、回答模式选择和引用展开。
8. 通过固定 fixture、自动化测试和 AI Eval 验证回答结构、拒答、冲突处理与推断标注。

本阶段明确不实现：

- 内置 AI 领域知识库关联、兜底检索或后台维护。
- PDF Canvas 渲染与 bbox 高亮；对应 `CITE-E2E-001/002`，不属于本阶段。
- 联网检索、Reranker、混合检索或索引重建。
- SSE/流式回答、RabbitMQ 异步问答。
- LangGraph Checkpointer、第二套会话存储或长期记忆。
- 开放式 ReAct、动态工具选择、反思循环或多 Agent。
- 多轮指代消解和自动问题改写；历史消息在本阶段用于保存和展示，每个问题必须可以独立检索。
- 用户反馈闭环或使用用户私有数据训练模型。

`QA-API-003` 在本阶段验证“当前个人知识库无证据时拒答”。TDD 中内置知识库也无证据的前置条件，待兜底能力实现后扩展为完整双层检索用例。

## 方案选择

采用同步的 Backend 编排方案：前端只访问 Java Backend；Backend 校验知识库和会话所有权、保存业务状态并调用 Python Agent；Python 运行 LangGraph 后返回结构化结果；Backend 校验引用归属并原子保存回答、引用与检索记录。

未选择的方案：

- 异步问答任务需要新增任务状态、RabbitMQ 路由和前端轮询，与当前同步 QA API 契约不一致。
- SSE 流式回答会使正文先于结构化引用和最终校验到达前端，增加首版的一致性风险。
- 前端直连 AI 服务会绕过 Java 的所有权校验、会话持久化和引用数据一致性。

## 总体架构

```text
Frontend QA Workspace
  -> Java QA API
     -> 校验用户、知识库和会话所有权
     -> 保存用户消息
     -> Python Agent API（X-PaperX-Internal-Token）
        -> LangGraph
           retrieve -> judge -> answer/refuse -> cite/validate
        -> 进程内复用 RetrievalService 与 MilvusChunkStore
     -> 校验 paperId/paragraphId 属于当前知识库
     -> 原子保存助手消息、qa_citations、retrieval_records
  -> 返回回答、引用、证据等级、相关论文和不确定性
```

### Java Backend

`qa` 模块负责：

- 知识库和会话所有权校验。
- 会话、消息和检索记录的持久化。
- 调用 Python Agent 内部 API。
- 区分正常回答、拒答和模型失败。
- 保证助手消息、引用和检索记录一起提交。

`citation` 模块负责：

- 验证 Agent 返回的论文与段落标识。
- 保存引用元数据。
- 展开引用并返回论文名、页码、原文和 bbox。

Java 不负责模型推理、证据判断、Prompt 或 LangGraph 节点实现。

### Python AI 服务

`agent` 模块负责：

- `LLMProvider` 抽象和 OpenAI-compatible 实现。
- LangGraph 状态、节点、边和编译。
- 回答模式 Prompt。
- 证据支持判断、拒答、冲突处理、推断标注和引用约束。
- 输出 Schema 校验。

`retrieval` 模块继续负责查询向量化和知识库过滤。Agent 通过依赖注入直接调用进程内 `RetrievalService`，不通过 HTTP 调用自身的 `/api/v1/retrieval/search`。

AI 服务不负责用户 JWT 鉴权、知识库所有权判断或会话持久化。

### Frontend

前端负责会话导航、消息展示、回答模式选择、发送状态、引用展开和错误状态，不直连 AI 服务，也不自行判断引用是否合法。

## LangGraph 设计

PaperX 首版采用显式 `StateGraph`，而不是通用 ReAct Agent。路径受控、终止条件明确，符合科研问答对引用与拒答的要求。

```text
START
  -> retrieve
  -> judge
       ├─ 至少一个 DIRECT 证据 -> answer -> cite -> END
       └─ 没有 DIRECT 证据    -> refuse -> END
```

### AgentState

状态分为输入、内部状态和输出：

| 类别 | 字段 | 用途 |
|---|---|---|
| 输入 | `session_id` | 调用追踪，不作为 LangGraph 持久化 thread |
| 输入 | `knowledge_base_id` | 强制限定检索范围 |
| 输入 | `question` | 本次独立问题 |
| 输入 | `answer_mode` | 七种回答模式之一 |
| 内部 | `retrieval_hits` | `RetrievalService` 返回的候选 chunk |
| 内部 | `judged_evidence` | 候选 chunk 的 DIRECT/INDIRECT/IRRELEVANT 判断 |
| 内部 | `evidence_level` | 确定性规则计算的 HIGH/MEDIUM/LOW |
| 内部 | `draft_answer` | LLM 的结构化回答草稿，只引用 chunk ID |
| 内部 | `refusal` | 无直接证据时的拒答内容 |
| 输出 | `answer` | 固定章节 Markdown |
| 输出 | `citations` | 从真实检索命中映射出的引用 |
| 输出 | `retrieved_papers` | 去重后的相关论文列表，最多 5 篇 |
| 输出 | `uncertainty` | 明确的不确定性说明 |
| 输出 | `status` | ANSWERED 或 REFUSED；分别映射数据库 SUCCEEDED 或 REFUSED |

首版不编译 Checkpointer。MySQL 的 `qa_sessions` 与 `qa_messages` 是会话唯一事实来源，避免图状态与业务状态形成双写。若后续需要中断恢复、流式节点状态或多轮记忆，再单独设计 LangGraph 持久化及与 MySQL 的边界。

### 节点职责

`retrieve`：

- 调用 `RetrievalService.search(knowledge_base_id, question, top_k=8)`。
- 只读取当前个人知识库。
- 保留完整 `chunkId`、文本、分数、论文 ID、段落 ID 集合和页码。
- 不在本节点判断所有权；所有权已由 Java 在调用 AI 前验证。

`judge`：

- 使用 LLM 结构化输出，把每个候选 chunk 标记为 `DIRECT`、`INDIRECT` 或 `IRRELEVANT`。
- 判断结果只能引用输入候选中的 chunk ID；未知 ID 使结果校验失败。
- 至少一个 `DIRECT` 才进入回答路径，否则进入拒答路径。
- 证据等级由代码依据通过校验的证据数量与论文数确定，不直接采用模型自报等级。

`answer`：

- 只接收 `DIRECT` 与 `INDIRECT` 证据。
- 生成固定回答章节和 `[C1]` 等引用标记。
- 多论文观点冲突时分别列出观点、年份或实验设置和各自证据，不强行合并为单一结论。
- 推断内容必须包含：“以下为基于论文证据的推断，不是论文原文结论。”
- 实验设计模式中的数据集、baseline 和消融建议必须绑定当前知识库证据。

`refuse`：

- 返回 `REFUSED` 与 `QA_EVIDENCE_NOT_FOUND`。
- 说明当前个人知识库没有足够直接证据。
- 列出缺失证据类型和建议补充的论文方向。
- 不调用内置库，不编造答案，不生成虚假引用。

`cite`：

- 将回答草稿引用的 chunk ID 映射到 `retrieval_hits`。
- 未知 chunk ID、关键结论无引用或实验建议无来源时校验失败。
- 从命中数据复制 paper/paragraph/page 信息，模型不生成业务 ID。
- 输出给 Backend 后，Backend 再对 MySQL 归属和 bbox 做最终校验与补全。

## 证据充分度

`judge` 对候选证据完成结构化相关性判断后，应用以下确定性规则：

- `HIGH`：至少 2 篇不同论文，且至少 2 个 `DIRECT` 段落。
- `MEDIUM`：至少 1 个 `DIRECT`，并存在额外 `DIRECT` 或 `INDIRECT` 证据。
- `LOW`：只有 1 个 `DIRECT` 段落，只允许有限结论并强化不确定性。
- 没有 `DIRECT`：拒答，不创建虚假证据等级。

`retrievedPapers` 从全部候选命中按最高分去重，最多返回 5 篇。`citations` 只包含实际用于支持回答的证据，两者不能混为一组。

## 回答模式

外部枚举固定为：

- `concise`
- `detailed`
- `academic`
- `table_compare`
- `review`
- `experiment_design`
- `evidence_only`

所有模式返回相同响应外壳。回答正文固定包含：

1. 结论。
2. 依据。
3. 引用来源。
4. 建议补充阅读。
5. 未找到证据的部分。

`uncertainty` 和 `evidenceLevel` 同时作为顶层字段返回，便于前端稳定展示和 Eval 自动检查。

模式差异：

- `concise`：压缩正文，不省略引用、不确定性和未找到证据。
- `detailed`：展开证据解释和适用边界。
- `academic`：使用审慎措辞，明确区分原文结论和推断。
- `table_compare`：在依据部分使用 Markdown 表格；证据不足以比较时明确说明。
- `review`：按技术路线、优缺点、冲突或趋势组织，但不声称库外背景事实。
- `experiment_design`：输出 baseline、数据集和消融实验；所有建议都必须有当前库引用。
- `evidence_only`：只列引用证据、原文片段和最小说明，不扩展综合结论。

## 数据模型

新增 Flyway 迁移，按 TDD 建立：

### qa_sessions

| 字段 | 说明 |
|---|---|
| `id` | 主键 |
| `knowledge_base_id` | 所属知识库 |
| `user_id` | 所属用户 |
| `title` | 会话标题，最长 120 字符 |
| `created_at`、`updated_at` | 排序和历史展示 |

### qa_messages

| 字段 | 说明 |
|---|---|
| `id` | 主键 |
| `session_id` | 所属会话 |
| `role` | USER 或 ASSISTANT |
| `content` | 用户问题或固定章节 Markdown 回答 |
| `answer_mode` | 助手回答模式，用户消息可空 |
| `evidence_level` | HIGH/MEDIUM/LOW，非成功回答可空 |
| `status` | SUCCEEDED、REFUSED 或 FAILED |
| `error_code` | 拒答或失败稳定错误码 |
| `uncertainty` | 助手不确定性说明 |
| `created_at` | 消息顺序 |

### qa_citations

| 字段 | 说明 |
|---|---|
| `id` | 主键 |
| `message_id` | 对应助手消息 |
| `paper_id` | 真实论文 ID |
| `paragraph_id` | 主引用段落 ID |
| `page_no` | PDF 页码 |
| `quote_text` | 引用原文片段 |
| `bbox_json` | 段落定位信息，可空 |
| `support_claim` | 本引用支持的回答结论 |
| `citation_label` | 回答中的 C1、C2 等稳定标记 |

### retrieval_records

| 字段 | 说明 |
|---|---|
| `id` | 主键 |
| `message_id` | 对应助手消息 |
| `query` | 本次检索问题 |
| `top_k` | 固定为 8 |
| `retrieved_paper_ids` | JSON 数组 |
| `retrieved_paragraph_ids` | JSON 数组 |
| `fallback_used` | 本阶段恒为 false |
| `created_at` | 审计和 Eval 追踪 |

会话删除级联消息、引用和检索记录。论文删除时 `qa_citations` 必须被清理；完整删除编排仍由后续 deletion 功能统一处理。用户问题与论文原文不进入训练或公开 Eval 数据集。

## API 契约

### 用户 API

`POST /api/v1/knowledge-bases/{kbId}/qa/sessions`

请求：

```json
{"title":"Transformer 方法比较"}
```

响应：

```json
{"sessionId":6101}
```

`POST /api/v1/qa/sessions/{sessionId}/messages`

请求：

```json
{"question":"这些论文使用了哪些数据集？","answerMode":"table_compare"}
```

成功响应：

```json
{
  "messageId": 6202,
  "status": "ANSWERED",
  "answer": "## 结论\n... [C1]\n\n## 依据\n...",
  "citations": [
    {
      "citationId": 6301,
      "label": "C1",
      "paperId": 4001,
      "paperTitle": "attention.pdf",
      "paragraphId": 7001,
      "pageNo": 3,
      "quoteText": "...",
      "supportClaim": "..."
    }
  ],
  "evidenceLevel": "MEDIUM",
  "retrievedPapers": [
    {"paperId":4001,"paperTitle":"attention.pdf","score":0.82}
  ],
  "uncertainty": "当前知识库只包含一组实验结果。"
}
```

拒答仍返回可渲染的业务结果：

```json
{
  "messageId": 6203,
  "status": "REFUSED",
  "errorCode": "QA_EVIDENCE_NOT_FOUND",
  "answer": "当前个人知识库没有足够证据支持该问题。",
  "citations": [],
  "evidenceLevel": null,
  "retrievedPapers": [],
  "uncertainty": "无法基于当前知识库形成可靠结论。",
  "missingEvidence": ["与问题直接相关的实验或方法论文"],
  "suggestedPaperDirections": ["补充包含相关任务与实验设置的论文"]
}
```

`GET /api/v1/qa/sessions/{sessionId}` 返回会话元数据和按创建时间排列的消息；助手消息包含已保存引用。

`GET /api/v1/knowledge-bases/{kbId}/qa/sessions` 返回当前用户在该知识库中的历史会话，按更新时间倒序，用于 `FE-E2E-006`。

`GET /api/v1/citations/{citationId}` 返回：

```json
{
  "citationId": 6301,
  "quoteText": "...",
  "paperId": 4001,
  "paperTitle": "attention.pdf",
  "paragraphId": 7001,
  "pageNo": 3,
  "bbox": [72.1, 130.4, 520.0, 168.2]
}
```

当前 `papers` 尚无正式解析标题字段，`paperTitle` 在本阶段明确使用 `original_filename`。后续论文元数据能力可以改为 `COALESCE(title, original_filename)`，但本阶段不伪造标题。

### AI 内部 API

`POST /api/v1/agent/answer`

请求使用 `X-PaperX-Internal-Token`：

```json
{
  "sessionId": 6101,
  "knowledgeBaseId": 3001,
  "question": "这些论文使用了哪些数据集？",
  "answerMode": "table_compare"
}
```

响应携带 `status`、`answer`、`citations`、`evidenceLevel`、`retrievedPapers`、`uncertainty`、完整检索 ID 列表和拒答字段。内部引用只包含 `chunkId` 与检索元数据；Citation 的数据库 ID 由 Backend 保存后生成。

## LLMProvider 与依赖

新增稳定的 `LLMProvider` 协议，至少提供一个结构化生成方法，并通过 Pydantic Schema 校验结果。首个真实实现兼容 OpenAI-style Chat Completions API，配置包括：

- `LLM_BASE_URL`
- `LLM_API_KEY`
- `LLM_MODEL`
- `LLM_TIMEOUT_SECONDS`
- `QA_RETRIEVAL_TOP_K=8`

自动化测试全部使用 fake provider，不访问网络。真实模型只用于显式的本地链路验收和 Eval。

AI 依赖统一更新在 `main/ai-service/requirements.txt`，`pyproject.toml` 继续只引用该文件。计划引入 LangGraph、LangChain Core 和 HTTP client 的最小依赖集合；实现时锁定兼容版本，并在同一变更中更新根目录 `SETUP.md`。

## Backend 调用与事务

消息提交流程：

1. 校验当前用户拥有会话和知识库。
2. 校验问题非空、不超过 4000 字，回答模式属于固定枚举。
3. 独立事务保存 USER 消息。
4. 在无数据库事务的状态下调用 AI 服务。
5. 对 AI 返回的每个 paper/paragraph 进行知识库归属校验，并读取 `paper_paragraphs.bbox_json`。
6. 成功时在一个事务中保存 ASSISTANT 消息、引用和检索记录。
7. 拒答时保存 `REFUSED/QA_EVIDENCE_NOT_FOUND` 消息和检索记录。
8. 模型超时、连接失败或 Provider 异常时保存 `FAILED/QA_MODEL_FAILED` 助手消息。
9. 模型输出不符合 Schema 或引用约束时保存 `FAILED/QA_RESPONSE_INVALID` 助手消息。

用户重试会产生一条新的问题消息；本阶段不引入幂等键。前端发送中禁用重复提交，降低误触重复。

## 安全与隐私

- 所有用户 QA 和 Citation API 都必须通过 JWT，并在查询中校验 owner ID，防止 IDOR。
- Backend 不信任 AI 返回的业务 ID；必须验证段落存在、属于论文，且论文属于当前知识库。
- AI 内部 API 只接受共享内部令牌，不接受用户 JWT。
- 问题最长 4000 字，标题最长 120 字，回答模式使用枚举。
- 日志默认只记录 session ID、message ID、耗时、模型名和错误码，不记录完整问题、回答、引用原文或 API key。
- LLM API key 只能来自环境变量，不进入数据库、响应、日志或源码。
- 用户私有问答与论文内容不自动加入 Eval 或训练数据。

## 前端体验

现有 `AskEntryPanel` 由禁用占位变为可用入口，跳转到：

```text
/knowledge-bases/{kbId}/qa
```

问答页面使用两栏布局：左侧为历史会话，主区域为当前消息流和输入区。这样避免把长回答、Markdown 表格和多引用塞入知识库工作台现有的 320px 侧栏。

主要组件：

- `qa/QaWorkspace`：加载会话、消息和发送状态。
- `qa/QaSessionList`：历史会话和新建会话。
- `qa/AnswerModeSelect`：七种固定模式。
- `qa/MessageList` 与 `qa/AnswerMessage`：问题、回答、拒答和失败状态。
- `citation/CitationList` 与 `citation/CitationCard`：引用摘要、展开和定位入口。
- `qa/EvidenceBadge`：HIGH/MEDIUM/LOW。

交互规则：

- 第一次提问前创建会话；也允许用户手工新建带标题的会话。
- 发送过程中禁用再次发送，并显示明确状态。
- `REFUSED` 使用证据不足状态，不显示成系统崩溃。
- `QA_MODEL_FAILED` 保留用户问题和失败记录，允许用户重新发送。
- 引用点击后先展开原文；“查看论文位置”跳转到 `/papers/{paperId}?page={pageNo}&paragraphId={paragraphId}`。
- 当前阶段论文详情页按 paragraph ID 定位到已有段落展示；PDF bbox 高亮不属于本阶段。

## 错误处理

稳定错误码：

- `QA_SESSION_NOT_FOUND`
- `QA_EVIDENCE_NOT_FOUND`
- `QA_MODEL_FAILED`
- `QA_RESPONSE_INVALID`
- `CITE_NOT_FOUND`

HTTP 行为：

- 无认证返回 401。
- 已认证但访问他人知识库、会话或引用返回 403。
- 不存在的自有资源返回相应 NOT_FOUND。
- 请求字段非法返回 400 `REQUEST_INVALID`。
- 证据不足返回 200 的 `REFUSED` 业务响应，确保前端能渲染拒答原因和补充建议。
- AI 连接、超时或模型失败返回 502 `QA_MODEL_FAILED`。
- AI 返回未知引用、缺少关键章节或 Schema 不合法返回 502 `QA_RESPONSE_INVALID`，不得保存为成功回答。

### 冷启动与结构化输出恢复

- 真实模型使用 `temperature=0`，证据判断 Prompt 必须给出本次命中数量和完整 chunk ID 清单。
- `judge` 漏项、重复或返回未知 chunk 时只重生成一次；第一次没有 `DIRECT` 时再判断一次，连续两次均无 `DIRECT` 才进入拒答。
- `answer` 的 Schema 输出或 `cite` 的动态模式/引用契约失败时只重生成一次，第二次仍失败才返回 `QA_RESPONSE_INVALID`。
- AI `AnswerDraft` 与最终 `AgentResult` 的 `uncertainty` 必须去除首尾空白后非空且不超过 2000 字符；即使没有发现额外不确定性也必须显式说明，避免 AI HTTP 200 后被 Backend 契约拒绝。
- `401/403/429` 不重试；连接错误、超时、`408` 和 `5xx` 在 1.5 秒后只重试一次，且不借机切换模型。
- 安全日志记录初始化/工作流失败、`judge/answer/cite` 受控恢复及上游传输重试，并携带必要的会话 ID、异常类型、上游状态码和耗时；不记录完整问题、回答、论文正文或 API Key。
- Backend 同步等待默认 `190s`，避免 AI 正在执行一次受控恢复时被原 `65s` 客户端超时提前截断。
- Frontend 的 Next.js rewrite 代理必须等待 `200s`，长于 Backend 的 `190s`；否则 HF Embedding 模型首次加载与真实回答超过 Next.js 默认 `30s` 时，页面会先得到代理 `HTTP_500`，即使 AI 随后返回 200。

### 已知低频观察项

- 人工验收曾观察到 1 次库内相关问题首次被判定为无证据、同题重问正常返回带引用回答；重复提问、重启各服务和新建会话后均未复现。
- 在没有可重复输入和逐阶段证据前，不对该现象猜测归因或增加额外重试。再次复现时必须保留知识库、会话、消息、回答模式及前后两次检索记录，并比较 `retrieval` 与 `judge` 阶段。
- 该观察项纳入后续 50 问专家质量门禁中的拒答正确率和证据充分度一致性复核。

## 测试设计

### Backend/API

- `QA-API-001`：拥有知识库的用户创建会话并获得 `sessionId`。
- `QA-API-002`：成功问答返回固定结构，并保存用户消息、助手消息、引用和检索记录。
- `QA-API-003`：个人知识库无证据时保存并返回拒答原因与补充论文方向。
- `QA-API-004`：`table_compare` 被传给 AI，结果包含表格结构。
- `CITE-API-001`：引用详情返回文件名、页码、段落与 bbox。
- `CITE-UNIT-001`：关键结论无引用、未知 chunk 引用或实验建议无证据时校验失败。
- `CITE-INT-001`：引用 paragraph 存在、归属同一 paper 且 paper 属于当前知识库。
- 补充所有权隔离、历史会话排序、非法模式、空问题、超长问题、模型超时和成功保存事务回滚测试。
- Java/Python Contract 测试固定内部请求和响应的字段、枚举、可空性和错误映射。

### AI/Agent

- `QA-UNIT-001`：编译图包含 `retrieve`、`judge`、`answer`、`refuse`、`cite`，并验证回答与拒答两条条件路径。
- `retrieve` 节点只把传入知识库 ID 交给 `RetrievalService`，默认 `top_k=8`。
- `judge` 拒绝未知 chunk ID；无 DIRECT 时路由拒答。
- 证据等级纯规则测试覆盖 HIGH/MEDIUM/LOW/拒答。
- `answer` 测试覆盖七种模式、固定章节、冲突观点、推断标识和实验数据集来源约束。
- `cite` 测试覆盖引用映射、关键结论引用和非法引用拒绝。
- Agent API 覆盖内部令牌、请求校验、Provider 异常和输出 Schema 失败。
- 自动测试使用 fake retrieval、fake LLM 和固定 chunk，不访问网络或真实 Milvus。

### Frontend

- `QA-E2E-001`：创建会话、发送问题并展示回答、引用与证据等级。
- `FE-E2E-005`：回答模式切换后请求携带对应 `answerMode`。
- `FE-E2E-006`：历史会话与消息可重新打开。
- `FE-UNIT-001`：引用卡片显示文件名、页码和定位入口。
- 补充发送中防重复、拒答、模型失败、引用展开和未授权访问测试。

### AI Eval

- `QA-EVAL-001`：回答包含结论、依据、引用、不确定性、补充阅读和未找到证据。
- `QA-EVAL-002`：冲突论文分别陈述观点和证据，不强行给单一结论。
- `QA-EVAL-003`：需要推断的回答包含固定推断标识。
- Eval case 保留 TDD 字段：category、question、fixture、expected behavior、required evidence、forbidden behavior、answer mode 和人工复核标记。
- 自动统计回答结构、引用字段、拒答、推断标识和证据等级；人工复核回答可接受性与引用命中。

开发时使用小型确定性 fixture 作为快速回归。最终质量验收使用 TDD 规定的 50 个专家问题，并达到：

- 回答可接受率 `>= 80%`。
- 引用命中率 `>= 85%`。
- 拒答正确率 `>= 90%`。
- 推断标注率 `100%`。
- 冲突处理通过率 `>= 90%`。
- 证据充分度一致性 `>= 85%`。

## 验收标准

功能完成必须满足：

- 用户只能创建和访问自己知识库下的会话。
- 真实 BGE、Milvus 和 OpenAI-compatible LLM 完成一次带引用回答。
- 无直接证据时稳定拒答且不编造。
- 关键结论绑定真实段落引用，引用可展开并跳转现有论文段落位置。
- 七种回答模式可用，历史问答可重新加载。
- Backend、AI 和 Frontend 对应 P0/P1 测试通过。
- Agent 或 Prompt 变更执行 QA Eval、Citation Eval 和 refusal 回归。
- 依赖和启动配置同步更新 `requirements.txt`、`.env.example` 与根目录 `SETUP.md`。

只有自动化测试、真实链路和要求的质量验收均通过，才能在 `AGENTS.md` 标记为“已完成”。若 50 问尚未执行，则只能记录实现完成、质量验收待完成的准确状态。
