# PaperX RAG 数据层 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 打通新解析论文从 Backend 段落入库、RabbitMQ Embedding 任务、本地 BGE 向量生成、Milvus 写入到知识库内语义检索的完整数据链路。

**Architecture:** Java Backend 在解析事务内保存段落并把索引状态置为 `PENDING`，仅在事务提交后发布轻量 Embedding 消息；Python AI 服务消费消息，读取带数据库 ID 的段落，按页切块、生成并校验向量后原子替换论文在 Milvus 中的数据。FastAPI 检索接口复用同一 Provider 和 Milvus collection，并强制按 `knowledge_base_id` 过滤。

**Tech Stack:** Java 21、Spring Boot 3.4、Spring Security、Spring AMQP、Flyway、MySQL、Python 3.11+、FastAPI、RabbitMQ、sentence-transformers、Milvus/pymilvus、pytest。

## Global Constraints

- Backend 保持模块化单体，代码只进入 `main/backend/src/main/java/com/paperx/paper` 与 `config`。
- AI 逻辑只进入 `main/ai-service/app/embedding`、`retrieval`、`api` 与复用的 `core`。
- 对应测试编号为 `EMB-UNIT-001`、`EMB-UNIT-002`、`EMB-INT-001`、`EMB-INT-002`。
- 模型固定为 `BAAI/bge-small-zh-v1.5`，向量维度固定为 512，索引版本固定为 `bge-small-zh-v1.5-v1`。
- Milvus collection 固定为 `paper_chunks_bge_small_zh_v1_5_v1`，度量固定为 `COSINE`。
- chunk 不跨页；目标 384 tokens、硬上限 480 tokens、长文本窗口重叠 40 tokens。
- 本阶段不实现 LLM 回答、LangGraph、重排、混合检索、内置知识库兜底、自动重试、死信队列、Outbox、历史回填或模型热切换。
- 所有 `/api/v1/internal/**` 请求必须携带 `X-PaperX-Internal-Token`。
- 每个生产行为先写会按预期失败的测试，再写最小实现。

---

## File Structure

- `main/backend/src/main/resources/db/migration/V8__paper_embedding_status.sql`：论文索引状态与错误字段。
- `main/backend/src/main/java/com/paperx/paper/PaperEmbeddingMessage.java`：RabbitMQ 消息契约。
- `main/backend/src/main/java/com/paperx/paper/PaperEmbeddingPublisher.java`：事务提交后发布消息。
- `main/backend/src/main/java/com/paperx/paper/PaperInternalController.java`：读取段落、回写索引状态。
- `main/backend/src/main/java/com/paperx/paper/PaperEmbeddingSourceResponse.java`：内部段落响应。
- `main/backend/src/main/java/com/paperx/paper/PaperEmbeddingStatusRequest.java`：内部状态请求。
- `main/backend/src/main/java/com/paperx/config/InternalServiceTokenFilter.java`：内部接口共享令牌验证。
- `main/ai-service/app/embedding/models.py`：段落、chunk、任务消息数据类。
- `main/ai-service/app/embedding/provider.py`：`EmbeddingProvider` 与 BGE 实现。
- `main/ai-service/app/embedding/chunker.py`：确定性页内混合切块。
- `main/ai-service/app/embedding/store.py`：Milvus collection、替换写入与检索。
- `main/ai-service/app/embedding/worker.py`：向量化用例与稳定错误码。
- `main/ai-service/app/core/embedding_consumer.py`：Embedding RabbitMQ 消费。
- `main/ai-service/app/core/embedding_worker.py`：独立 worker 入口。
- `main/ai-service/app/retrieval/service.py`：查询向量化与知识库过滤。
- `main/ai-service/app/api/retrieval.py`：`POST /api/v1/retrieval/search`。
- `main/ai-service/tests/test_chunker.py`：切块行为。
- `main/ai-service/tests/test_embedding_worker.py`：`EMB-UNIT-001/002` 与失败清理。
- `main/ai-service/tests/test_embedding_consumer.py`：消息解码。
- `main/ai-service/tests/test_retrieval.py`：过滤、排序和 API 契约。
- `main/ai-service/tests/test_milvus_integration.py`：`EMB-INT-001/002`、隔离与幂等。

---

### Task 1: Backend 索引状态、提交后消息与内部契约

**Files:**
- Create: `main/backend/src/main/resources/db/migration/V8__paper_embedding_status.sql`
- Create: `main/backend/src/main/java/com/paperx/paper/PaperEmbeddingMessage.java`
- Create: `main/backend/src/main/java/com/paperx/paper/PaperEmbeddingPublisher.java`
- Create: `main/backend/src/main/java/com/paperx/paper/PaperEmbeddingSourceResponse.java`
- Create: `main/backend/src/main/java/com/paperx/paper/PaperEmbeddingStatusRequest.java`
- Create: `main/backend/src/main/java/com/paperx/paper/PaperInternalController.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperRepository.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperParseCallbackService.java`
- Modify: `main/backend/src/main/java/com/paperx/config/RabbitConfig.java`
- Test: `main/backend/src/test/java/com/paperx/paper/PaperParseCallbackApiTest.java`
- Test: `main/backend/src/test/java/com/paperx/paper/PaperInternalApiTest.java`
- Test: `main/backend/src/test/java/com/paperx/config/RabbitConfigTest.java`

**Interfaces:**
- Produces: `PaperEmbeddingMessage(Long paperId, Long knowledgeBaseId, String embeddingVersion)`.
- Produces: `PaperEmbeddingPublisher.publishAfterCommit(PaperEmbeddingMessage message)`.
- Produces: `GET /api/v1/internal/papers/{paperId}/paragraphs`.
- Produces: `POST /api/v1/internal/papers/{paperId}/embedding-status`.

- [x] **Step 1: Write failing Backend tests**

Extend the callback test to assert successful parsing leaves `papers.status='PARSED'`, sets `embedding_status='PENDING'`, and captures exactly one message with version `bge-small-zh-v1.5-v1`. Add internal API tests asserting ordered paragraph metadata and `PROCESSING`/`SUCCEEDED`/`FAILED` updates never change `papers.status` away from `PARSED`. Extend `RabbitConfigTest` with:

```java
@Test
void declaresDurableEmbeddingQueueAndBinding() {
    TopicExchange exchange = rabbitConfig.paperEmbeddingExchange();
    Queue queue = rabbitConfig.paperEmbeddingQueue();
    Binding binding = rabbitConfig.paperEmbeddingBinding(queue, exchange);

    assertThat(queue.getName()).isEqualTo("paperx.ai.embedding");
    assertThat(queue.isDurable()).isTrue();
    assertThat(binding.getExchange()).isEqualTo("paperx.paper.embedding");
    assertThat(binding.getRoutingKey()).isEqualTo("paper.embedding.requested");
}
```

- [x] **Step 2: Run Backend tests and verify RED**

Run:

```powershell
cd main/backend
mvn -Dtest=RabbitConfigTest,PaperParseCallbackApiTest,PaperInternalApiTest test
```

Expected: FAIL because the embedding beans, migration columns, publisher and internal API do not exist.

- [x] **Step 3: Add schema and message contract**

Create the migration:

```sql
alter table papers
    add column embedding_status varchar(30) not null default 'NOT_STARTED',
    add column embedding_error_code varchar(80) null,
    add column embedding_error_message varchar(1000) null,
    add column indexed_at timestamp null;
```

Create the message record:

```java
public record PaperEmbeddingMessage(Long paperId, Long knowledgeBaseId, String embeddingVersion)
        implements Serializable {}
```

- [x] **Step 4: Implement transaction-safe publication and repository operations**

`markParseSucceeded` must save paragraphs and set `embedding_status='PENDING'` in the same transaction. `PaperParseCallbackService` constructs the message from the task's paper and knowledge base and delegates to `publishAfterCommit`; the publisher registers a `TransactionSynchronization` whose `afterCommit()` calls `RabbitTemplate.convertAndSend("paperx.paper.embedding", "paper.embedding.requested", message)`. The repository exposes ordered source reads and one status update statement that sets/clears error fields and sets `indexed_at` only for `SUCCEEDED`.

- [x] **Step 5: Implement internal API**

Use these exact JSON shapes:

```json
{"paperId":4001,"knowledgeBaseId":3001,"paragraphs":[{"id":7001,"pageNo":1,"paragraphIndex":0,"text":"..."}]}
```

```json
{"status":"FAILED","errorCode":"EMB_MODEL_FAILED","errorMessage":"model unavailable"}
```

Reject statuses other than `PROCESSING`, `SUCCEEDED`, and `FAILED` with HTTP 400.

- [x] **Step 6: Run Backend tests and verify GREEN**

Run the Step 2 command. Expected: all selected tests PASS.

---

### Task 2: 内部服务令牌

**Files:**
- Create: `main/backend/src/main/java/com/paperx/config/InternalServiceTokenFilter.java`
- Modify: `main/backend/src/main/java/com/paperx/config/SecurityConfig.java`
- Modify: `main/backend/src/main/resources/application.yml`
- Modify: `main/backend/src/main/resources/application-local.yml`
- Modify: `main/backend/src/main/resources/application-test.yml`
- Modify: `main/ai-service/app/core/settings.py`
- Modify: `main/ai-service/app/core/backend_client.py`
- Modify: `main/ai-service/tests/test_backend_client.py`
- Test: `main/backend/src/test/java/com/paperx/paper/PaperInternalApiTest.java`

**Interfaces:**
- Header: `X-PaperX-Internal-Token`.
- Configuration: `paperx.internal-token` / `PAPERX_INTERNAL_TOKEN`.

- [x] **Step 1: Write failing authentication tests**

Add Backend cases where the internal API returns 401 without/wrong token and 200 with `test-internal-token`. Extend Python callback tests with:

```python
assert requests[0][0].headers["X-paperx-internal-token"] == "test-internal-token"
```

- [x] **Step 2: Run tests and verify RED**

Run:

```powershell
cd main/backend
mvn -Dtest=PaperInternalApiTest test
cd ../ai-service
pytest tests/test_backend_client.py -q
```

Expected: Backend accepts missing tokens and Python omits the header.

- [x] **Step 3: Implement the filter and client header**

The filter applies only to `/api/v1/internal/`, compares the configured token with `MessageDigest.isEqual`, returns `ApiError("AUTH_UNAUTHORIZED", "Invalid internal service token.")` on mismatch, and otherwise continues the chain. `BackendCallbackClient` accepts `internal_token` and adds the header to every callback; `Settings` reads `PAPERX_INTERNAL_TOKEN`.

- [x] **Step 4: Run tests and verify GREEN**

Run the Step 2 commands. Expected: all selected tests PASS.

---

### Task 3: 页内混合切块与 EmbeddingProvider

**Files:**
- Create: `main/ai-service/app/embedding/models.py`
- Create: `main/ai-service/app/embedding/provider.py`
- Create: `main/ai-service/app/embedding/chunker.py`
- Create: `main/ai-service/tests/test_chunker.py`
- Create: `main/ai-service/tests/test_embedding_provider.py`
- Modify: `main/ai-service/pyproject.toml`

**Interfaces:**
- Produces: `EmbeddingProvider.model_id`, `.dimension`, `.count_tokens(text)`, `.embed_documents(texts)`, `.embed_query(text)`.
- Produces: `chunk_paragraphs(paper_id, paragraphs, token_counter, target_tokens=384, max_tokens=480, overlap_tokens=40) -> list[PaperChunk]`.

- [x] **Step 1: Write failing chunk and provider tests**

Cover: adjacent short paragraphs merge on one page; page boundaries force a new chunk; long paragraphs split below 480 tokens; source IDs remain ordered; chunk IDs equal `paper-4001-v1-chunk-0`; two fake providers can be swapped without caller changes (`EMB-UNIT-001`). Use a character-count fake tokenizer so tests never download a model.

- [x] **Step 2: Run tests and verify RED**

Run:

```powershell
cd main/ai-service
pytest tests/test_chunker.py tests/test_embedding_provider.py -q
```

Expected: collection errors because the modules do not exist.

- [x] **Step 3: Implement minimal models and chunker**

Use immutable dataclasses for `SourceParagraph` and `PaperChunk`. Normalize whitespace with `" ".join(text.split())`, split sentences after Chinese/English terminal punctuation, use a token-count-guided character binary search only when a sentence exceeds 480 tokens, and never combine different pages. `paragraph_id` is the first ID in `paragraph_ids`.

- [x] **Step 4: Implement Provider protocol and BGE adapter**

`SentenceTransformerEmbeddingProvider` lazily imports and loads `SentenceTransformer(model_name)`, uses normalized embeddings, exposes tokenizer length for token counting, and verifies the returned vector count. Add only `sentence-transformers` and `pymilvus` to `pyproject.toml`.

- [x] **Step 5: Run tests and verify GREEN**

Run the Step 2 command. Expected: all tests PASS without network/model download.

---

### Task 4: Milvus 替换写入与 Embedding worker

**Files:**
- Create: `main/ai-service/app/embedding/store.py`
- Create: `main/ai-service/app/embedding/worker.py`
- Modify: `main/ai-service/app/core/backend_client.py`
- Modify: `main/ai-service/app/core/settings.py`
- Create: `main/ai-service/tests/test_embedding_worker.py`
- Create: `main/ai-service/tests/test_milvus_integration.py`

**Interfaces:**
- Produces: `EmbeddingWorker.handle(EmbeddingTaskMessage) -> None`.
- Produces: `MilvusChunkStore.replace_paper_chunks(chunks, vectors, model_id)`.
- Produces: `MilvusChunkStore.search(knowledge_base_id, vector, top_k) -> list[SearchHit]`.

- [x] **Step 1: Write failing worker tests**

`EMB-UNIT-002` supplies a 3-dimensional fake provider while expected dimension is 512 and asserts `EMB_DIMENSION_MISMATCH` is reported and store writes are zero. Add success, source-not-found, model-failure, store-failure and best-effort cleanup cases using small recording fakes.

- [x] **Step 2: Run worker tests and verify RED**

Run:

```powershell
cd main/ai-service
pytest tests/test_embedding_worker.py -q
```

Expected: FAIL because `EmbeddingWorker` and store protocol do not exist.

- [x] **Step 3: Implement worker orchestration**

The exact order is: report `PROCESSING`; fetch source; chunk; embed all documents; validate every vector dimension before any write; replace paper chunks; report `SUCCEEDED`. Map errors to `EMB_SOURCE_NOT_FOUND`, `EMB_MODEL_FAILED`, `EMB_DIMENSION_MISMATCH`, or `EMB_MILVUS_FAILED`; on store failure call `delete_paper(paper_id)` best-effort, report `FAILED`, and return normally so the Rabbit message can be acknowledged.

- [x] **Step 4: Implement Milvus store**

Create the collection lazily with the exact fields from the design, primary key `chunk_id`, vector dimension 512, and a COSINE index. Replacement deletes `paper_id == N`, flushes, inserts one batch, and flushes. Search uses `filter="knowledge_base_id == N"`, requests every citation field, and returns score-descending hits.

- [x] **Step 5: Add opt-in real Milvus integration tests**

Gate the test module with `RUN_MILVUS_TESTS=1`; test `EMB-INT-001`, `EMB-INT-002`, knowledge-base isolation and duplicate-free replacement against `localhost:19530`, using deterministic 4-dimensional test vectors and a unique test collection deleted in fixture cleanup.

- [x] **Step 6: Run unit tests and, when Milvus is available, integration tests**

Run:

```powershell
pytest tests/test_embedding_worker.py -q
$env:RUN_MILVUS_TESTS='1'; pytest tests/test_milvus_integration.py -q
```

Expected: worker tests PASS; integration tests PASS when the local Milvus dependency is running, otherwise remain explicitly SKIPPED without the opt-in flag.

---

### Task 5: 独立 RabbitMQ worker 与检索 API

**Files:**
- Create: `main/ai-service/app/core/embedding_consumer.py`
- Create: `main/ai-service/app/core/embedding_worker.py`
- Create: `main/ai-service/app/retrieval/service.py`
- Create: `main/ai-service/app/api/retrieval.py`
- Modify: `main/ai-service/app/main.py`
- Modify: `main/ai-service/pyproject.toml`
- Create: `main/ai-service/tests/test_embedding_consumer.py`
- Create: `main/ai-service/tests/test_retrieval.py`

**Interfaces:**
- Produces script: `paperx-embedding-worker`.
- Produces API: `POST /api/v1/retrieval/search`.

- [x] **Step 1: Write failing consumer and retrieval tests**

Assert the Java JSON message decodes to `EmbeddingTaskMessage(4001, 3001, "bge-small-zh-v1.5-v1")`. Assert retrieval embeds the query, calls the store with knowledge base 3001 and requested `topK`, sorts by score, returns the exact camelCase citation response, rejects missing/wrong internal tokens, rejects blank query, and limits `topK` to 1..20.

- [x] **Step 2: Run tests and verify RED**

Run:

```powershell
cd main/ai-service
pytest tests/test_embedding_consumer.py tests/test_retrieval.py -q
```

Expected: FAIL because consumer/service/router do not exist.

- [x] **Step 3: Implement independent consumer**

Declare durable exchange `paperx.paper.embedding`, queue `paperx.ai.embedding`, routing key `paper.embedding.requested`; build one Provider/store/backend client per process; acknowledge after `worker.handle` returns.

- [x] **Step 4: Implement retrieval service and FastAPI router**

Use Pydantic fields `knowledgeBaseId`, `query`, `topK=5`; require `X-PaperX-Internal-Token`; call `embed_query`, validate 512 dimensions, search only the requested knowledge base, and map `SearchHit` to the documented response.

- [x] **Step 5: Run tests and verify GREEN**

Run the Step 2 command. Expected: all tests PASS.

---

### Task 6: 配置、回归、人工链路与进度

**Files:**
- Modify: `main/.env.example`
- Modify: `main/README.md`
- Modify: `main/backend/src/main/resources/application-local.yml`
- Modify: `main/backend/src/main/resources/application-test.yml`
- Modify: `AGENTS.md`

- [x] **Step 1: Document exact runtime configuration**

Add `PAPERX_INTERNAL_TOKEN`, `MILVUS_HOST`, `MILVUS_PORT`, `MILVUS_COLLECTION`, `EMBEDDING_MODEL`, and `EMBEDDING_DIMENSION`. Document separate parse and embedding worker commands and a token-authenticated retrieval example.

- [x] **Step 2: Run full automated regression**

Run:

```powershell
cd main/ai-service
pytest -q
cd ../backend
mvn test
```

Expected: all non-opt-in tests PASS.

- [ ] **Step 3: Run real dependency checks**

With Docker Compose dependencies running, run the Milvus integration tests and upload one PDF. Confirm `papers.status='PARSED'`, `embedding_status='SUCCEEDED'`, and retrieval returns `paperId`, `paragraphId`, `paragraphIds`, `pageNo`, text and score for only the requested knowledge base.

- [x] **Step 4: Update development progress**

Only if Step 2 and the required integration/acceptance checks pass, change RAG 数据层 to `已完成`; otherwise record the precise partial state such as `后端与 AI 单元链路已完成，Milvus 集成待验收` and list the passed test commands.

---

## Self-Review

### Spec Coverage

- 独立解析/索引状态、提交后消息与内部段落 API：Task 1。
- 内部接口共享令牌：Task 2。
- 混合切块与 `EmbeddingProvider` 可替换：Task 3，覆盖 `EMB-UNIT-001`。
- 512 维校验、Milvus 写入、回溯、幂等与失败清理：Task 4，覆盖 `EMB-UNIT-002`、`EMB-INT-001`、`EMB-INT-002`。
- RabbitMQ 独立消费与知识库严格过滤检索：Task 5。
- 配置、回归、人工验收和进度真实性：Task 6。

### Placeholder Scan

计划不包含待定实现项；错误码、路径、消息字段、配置名、测试命令和预期结果均已固定。真实 BGE 下载不进入自动单元测试，真实 Milvus 测试使用显式环境开关。

### Type Consistency

- Java `PaperEmbeddingMessage` 的 `paperId`、`knowledgeBaseId`、`embeddingVersion` 与 Python `EmbeddingTaskMessage` 完全一致。
- Backend 段落字段 `id/pageNo/paragraphIndex/text` 与 Python source 模型一致。
- Milvus 与 API 回溯字段统一为 `chunkId/text/score/paperId/paragraphId/paragraphIds/pageNo`。
