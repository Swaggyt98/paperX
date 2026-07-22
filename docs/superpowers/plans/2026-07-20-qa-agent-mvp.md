# PaperX QA/Agent 问答 MVP Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在当前个人知识库 RAG 数据层之上，实现基于 LangGraph 的同步问答、证据判断、拒答、七种回答模式、段落级引用、会话历史、前端聊天和 AI Eval 闭环。

**Architecture:** Frontend 只调用 Java Backend；Backend 校验知识库与会话所有权并持久化消息，通过内部令牌同步调用 Python Agent API。Python 使用显式 `StateGraph` 执行 `retrieve -> judge -> answer/refuse -> cite`，直接复用进程内 `RetrievalService`；Backend 对返回的引用再次执行 MySQL 归属校验后，原子保存助手消息、引用和检索记录。

**Tech Stack:** Java 21、Spring Boot 3.4、Spring Security、Flyway、MySQL、Python 3.11+、FastAPI、Pydantic、LangChain Core、LangGraph、OpenAI-compatible Chat API、Milvus、Next.js 15、React 19、TypeScript 5.7、JUnit 5、pytest、Vitest、Playwright。

## Global Constraints

- 设计依据固定为 `docs/superpowers/specs/2026-07-20-qa-agent-mvp-design.md` 和 TDD 的 `QA-API-001..004`、`QA-UNIT-001`、`QA-EVAL-001..003`、`QA-E2E-001`、`CITE-API-001`、`CITE-UNIT-001`、`CITE-INT-001`、`FE-UNIT-001`、`FE-E2E-005/006`。
- 只检索当前个人知识库；不实现内置知识库关联、兜底检索或后台维护，`retrieval_records.fallback_used` 恒为 `false`。
- LangGraph 固定使用显式 `StateGraph`，节点为 `retrieve`、`judge`、`answer`、`refuse`、`cite`；不使用 Checkpointer、ReAct、动态工具、反思循环或多 Agent。
- 问答同步返回完整结果；不实现 SSE、WebSocket 或 RabbitMQ 异步问答。
- 每个问题独立检索；不实现多轮指代消解、问题改写或长期记忆。
- 检索固定 `top_k=8`，`retrievedPapers` 按论文去重后最多返回 5 篇。
- 回答模式固定为 `concise`、`detailed`、`academic`、`table_compare`、`review`、`experiment_design`、`evidence_only`。
- 证据等级规则固定为：2 篇论文且至少 2 个 DIRECT 为 HIGH；至少 1 个 DIRECT 且有额外 DIRECT/INDIRECT 为 MEDIUM；仅 1 个 DIRECT 为 LOW；无 DIRECT 必须拒答。
- 模型只能引用实际检索结果中的 `chunkId`；Backend 必须验证 paper、paragraph 与当前知识库的归属。
- MySQL 的 `qa_sessions` 与 `qa_messages` 是会话唯一事实来源；Agent 不直接写 MySQL。
- 所有 `/api/v1/agent/**` 请求必须携带 `X-PaperX-Internal-Token`。
- PDF Canvas 与 bbox 高亮不属于本阶段；引用只展开原文并定位现有论文段落。
- AI 依赖只维护在 `main/ai-service/requirements.txt`，`pyproject.toml` 只引用该文件；依赖或启动配置变化必须同步更新根目录 `SETUP.md`。
- 每个生产行为先写会按预期失败的测试，再写最小实现；自动测试不得访问真实 LLM 或下载模型。

---

## File Structure

### AI service

- `main/ai-service/app/agent/models.py`：回答模式、证据判断、回答草稿、图状态与最终结果类型。
- `main/ai-service/app/agent/provider.py`：`LLMProvider` 协议和 OpenAI-compatible LangChain 实现。
- `main/ai-service/app/agent/prompts.py`：证据判断和七种回答模式的系统约束。
- `main/ai-service/app/agent/evidence.py`：候选 ID 校验与确定性证据等级规则。
- `main/ai-service/app/agent/nodes.py`：五个单一职责 LangGraph 节点。
- `main/ai-service/app/agent/graph.py`：条件路由、图编译和调用门面。
- `main/ai-service/app/api/dependencies.py`：AI 内部接口共享令牌依赖。
- `main/ai-service/app/api/agent.py`：`POST /api/v1/agent/answer` 契约和错误映射。
- `main/ai-service/app/eval/qa_models.py`：Eval case、结果与指标 Schema。
- `main/ai-service/app/eval/qa_runner.py`：确定性自动评分与 JSON 报告。
- `main/ai-service/fixtures/qa_eval_cases.json`：七类最小 Eval smoke case。

### Backend

- `main/backend/src/main/resources/db/migration/V10__qa_schema.sql`：会话、消息、引用和检索记录表。
- `main/backend/src/main/java/com/paperx/qa/QaAnswerMode.java`：七种回答模式枚举。
- `main/backend/src/main/java/com/paperx/qa/QaRepository.java`：会话、消息、检索记录和引用的 JDBC 持久化。
- `main/backend/src/main/java/com/paperx/qa/QaSessionService.java`：会话所有权、创建、列表和历史读取。
- `main/backend/src/main/java/com/paperx/qa/QaAnswerService.java`：用户消息、AI 调用、引用校验与最终保存编排。
- `main/backend/src/main/java/com/paperx/qa/AiAgentClient.java`：内部 Agent HTTP client。
- `main/backend/src/main/java/com/paperx/qa/QaController.java`：TDD QA 用户 API。
- `main/backend/src/main/java/com/paperx/qa/*.java`：精确请求与响应 record、稳定异常类型。
- `main/backend/src/main/java/com/paperx/citation/CitationRepository.java`：引用详情查询。
- `main/backend/src/main/java/com/paperx/citation/CitationService.java`：引用所有权校验。
- `main/backend/src/main/java/com/paperx/citation/CitationController.java`：`GET /api/v1/citations/{citationId}`。

### Frontend

- `main/frontend/src/app/knowledge-bases/[id]/qa/page.tsx`：独立问答页面。
- `main/frontend/src/components/qa/QaWorkspace.tsx`：会话加载、选择、创建和发送编排。
- `main/frontend/src/components/qa/QaSessionList.tsx`：历史会话。
- `main/frontend/src/components/qa/AnswerModeSelect.tsx`：七种模式。
- `main/frontend/src/components/qa/MessageList.tsx`：用户、回答、拒答与失败消息。
- `main/frontend/src/components/qa/AnswerMessage.tsx`：固定回答 Markdown 与状态。
- `main/frontend/src/components/qa/EvidenceBadge.tsx`：HIGH/MEDIUM/LOW。
- `main/frontend/src/components/citation/CitationList.tsx`：引用集合。
- `main/frontend/src/components/citation/CitationCard.tsx`：展开原文和论文定位链接。
- `main/frontend/src/lib/api.ts`、`main/frontend/src/types/index.ts`：QA/Citation 契约。

---

### Task 1: AI Agent 契约、配置与 LLMProvider

**Files:**
- Modify: `main/ai-service/requirements.txt`
- Modify: `main/ai-service/app/core/settings.py`
- Create: `main/ai-service/app/agent/models.py`
- Create: `main/ai-service/app/agent/provider.py`
- Create: `main/ai-service/app/agent/prompts.py`
- Create: `main/ai-service/tests/test_agent_models.py`
- Create: `main/ai-service/tests/test_llm_provider.py`
- Modify: `main/ai-service/tests/test_settings.py`

**Interfaces:**
- Produces: `AnswerMode`, `SupportLabel`, `EvidenceDecision`, `EvidenceJudgment`, `EvidenceLevel`, `AnswerSection`, `AnswerDraft`, `AgentCitation`, `RetrievedPaper`, `AgentResult`, `InvalidAgentOutput`.
- Produces: `LLMProvider.judge(question, hits)` and `LLMProvider.answer(question, mode, evidence_level, hits)`.
- Produces settings: `llm_base_url`, `llm_api_key`, `llm_model`, `llm_timeout_seconds`, `qa_retrieval_top_k`.

- [ ] **Step 1: Write failing model and settings tests**

Create tests that fix the public enums and reject incomplete structured output:

```python
def test_answer_modes_match_tdd_contract() -> None:
    assert [mode.value for mode in AnswerMode] == [
        "concise", "detailed", "academic", "table_compare",
        "review", "experiment_design", "evidence_only",
    ]


def test_answer_draft_requires_conclusion_citations() -> None:
    with pytest.raises(ValidationError):
        AnswerDraft(
            conclusion="Supported claim",
            conclusion_citation_chunk_ids=[],
            sections=[],
            suggested_reading=[],
            unsupported_parts=[],
            uncertainty="",
            contains_inference=False,
        )


def test_agent_settings_have_stable_defaults(monkeypatch) -> None:
    monkeypatch.setenv("PAPERX_INTERNAL_TOKEN", "test-token")
    monkeypatch.setenv("LLM_API_KEY", "secret")
    monkeypatch.setenv("LLM_MODEL", "test-model")
    settings = Settings()
    assert settings.llm_base_url == "https://api.openai.com/v1"
    assert settings.llm_timeout_seconds == 60.0
    assert settings.qa_retrieval_top_k == 8
```

- [ ] **Step 2: Run tests and verify RED**

Run:

```powershell
cd main/ai-service
pytest tests/test_agent_models.py tests/test_settings.py -q
```

Expected: collection/import failure because Agent models and LLM settings do not exist.

- [ ] **Step 3: Add minimal dependency and settings contract**

Append only these runtime dependencies to `requirements.txt`:

```text
langgraph>=1.2,<1.3
langchain-core>=1.4,<1.5
langchain-openai>=1.3,<1.4
```

Add fields to `Settings`:

```python
llm_base_url: str = os.getenv("LLM_BASE_URL", "https://api.openai.com/v1")
llm_api_key: str = os.getenv("LLM_API_KEY", "")
llm_model: str = os.getenv("LLM_MODEL", "")
llm_timeout_seconds: float = float(os.getenv("LLM_TIMEOUT_SECONDS", "60"))
qa_retrieval_top_k: int = int(os.getenv("QA_RETRIEVAL_TOP_K", "8"))
```

Do not add the same dependencies to `pyproject.toml`.

- [ ] **Step 4: Implement exact structured models**

Use string enums and Pydantic models. The core shapes must be:

```python
class AnswerMode(str, Enum):
    CONCISE = "concise"
    DETAILED = "detailed"
    ACADEMIC = "academic"
    TABLE_COMPARE = "table_compare"
    REVIEW = "review"
    EXPERIMENT_DESIGN = "experiment_design"
    EVIDENCE_ONLY = "evidence_only"


class SupportLabel(str, Enum):
    DIRECT = "DIRECT"
    INDIRECT = "INDIRECT"
    IRRELEVANT = "IRRELEVANT"


class EvidenceLevel(str, Enum):
    HIGH = "HIGH"
    MEDIUM = "MEDIUM"
    LOW = "LOW"


class EvidenceDecision(BaseModel):
    chunk_id: str
    support: SupportLabel


class EvidenceJudgment(BaseModel):
    decisions: list[EvidenceDecision]


class AnswerSection(BaseModel):
    heading: str
    content: str
    citation_chunk_ids: list[str]


class AnswerDraft(BaseModel):
    conclusion: str
    conclusion_citation_chunk_ids: list[str] = Field(min_length=1)
    sections: list[AnswerSection]
    suggested_reading: list[str]
    unsupported_parts: list[str]
    uncertainty: str
    contains_inference: bool
```

`AgentResult.status` is `ANSWERED` or `REFUSED`; answered results require `evidence_level`, while refused results require `error_code="QA_EVIDENCE_NOT_FOUND"` and no citations.

Define `InvalidAgentOutput(ValueError)` in the same module so evidence, graph and API layers share one stable contract-validation exception.

- [ ] **Step 5: Write failing Provider adapter tests**

Inject a fake chat model whose `with_structured_output(schema)` records the schema and whose `invoke(messages)` returns fixed models. Assert:

```python
judgment = provider.judge("What dataset?", hits)
assert judgment.decisions[0].chunk_id == "paper-1-v1-chunk-0"
assert fake.schemas == [EvidenceJudgment]

draft = provider.answer("What dataset?", AnswerMode.ACADEMIC, EvidenceLevel.LOW, hits)
assert draft.conclusion == "The paper uses Dataset A."
assert fake.schemas[-1] is AnswerDraft
```

- [ ] **Step 6: Implement LLMProvider and prompt boundaries**

Define the protocol exactly:

```python
class LLMProvider(Protocol):
    def judge(self, question: str, hits: tuple[SearchHit, ...]) -> EvidenceJudgment: ...

    def answer(
        self,
        question: str,
        mode: AnswerMode,
        evidence_level: EvidenceLevel,
        hits: tuple[SearchHit, ...],
    ) -> AnswerDraft: ...
```

`OpenAICompatibleLLMProvider` constructs `ChatOpenAI(model=model, api_key=api_key, base_url=base_url, timeout=timeout)` and uses `with_structured_output`. `prompts.py` must include the fixed inference sentence and explicit rules that unknown chunk IDs, library-external datasets and unsupported claims are forbidden.

- [ ] **Step 7: Run Task 1 tests and verify GREEN**

Run:

```powershell
pytest tests/test_agent_models.py tests/test_llm_provider.py tests/test_settings.py -q
```

Expected: all selected tests PASS without network access.

- [ ] **Step 8: Commit Task 1**

```powershell
git add main/ai-service/requirements.txt main/ai-service/app/core/settings.py main/ai-service/app/agent main/ai-service/tests/test_agent_models.py main/ai-service/tests/test_llm_provider.py main/ai-service/tests/test_settings.py
git commit -m "feat: add agent contracts and llm provider"
```

---

### Task 2: LangGraph 节点、证据策略与完整状态机

**Files:**
- Create: `main/ai-service/app/agent/evidence.py`
- Create: `main/ai-service/app/agent/nodes.py`
- Create: `main/ai-service/app/agent/graph.py`
- Create: `main/ai-service/tests/test_evidence_policy.py`
- Create: `main/ai-service/tests/test_agent_nodes.py`
- Create: `main/ai-service/tests/test_agent_graph.py`

**Interfaces:**
- Consumes: Task 1 `LLMProvider` and Agent models; existing `RetrievalService.search(knowledge_base_id, query, top_k)`.
- Produces: `evidence_level(hits, decisions) -> EvidenceLevel | None`.
- Produces: `AgentNodes.retrieve/judge/answer/refuse/cite`.
- Produces: `build_agent_graph(nodes) -> CompiledStateGraph` and `AgentWorkflow.invoke(...) -> AgentResult`.

- [ ] **Step 1: Write failing evidence policy tests**

Use `SearchHit` fixtures with distinct paper IDs and assert all four branches:

```python
assert evidence_level(two_papers, two_direct) is EvidenceLevel.HIGH
assert evidence_level(one_paper_two_hits, one_direct_one_indirect) is EvidenceLevel.MEDIUM
assert evidence_level(one_paper_one_hit, one_direct) is EvidenceLevel.LOW
assert evidence_level(one_paper_one_hit, one_irrelevant) is None

with pytest.raises(InvalidAgentOutput, match="unknown chunk"):
    validate_decisions(hits, EvidenceJudgment(
        decisions=[EvidenceDecision(chunk_id="invented", support=SupportLabel.DIRECT)]
    ))
```

- [ ] **Step 2: Run evidence tests and verify RED**

Run `pytest tests/test_evidence_policy.py -q`.

Expected: import failure because `evidence.py` does not exist.

- [ ] **Step 3: Implement deterministic evidence policy**

Implementation rules:

```python
def evidence_level(hits, decisions):
    by_id = {hit.chunk_id: hit for hit in hits}
    validate_decisions(hits, decisions)
    supported = [d for d in decisions.decisions if d.support is not SupportLabel.IRRELEVANT]
    direct = [d for d in supported if d.support is SupportLabel.DIRECT]
    if not direct:
        return None
    direct_papers = {by_id[d.chunk_id].paper_id for d in direct}
    if len(direct) >= 2 and len(direct_papers) >= 2:
        return EvidenceLevel.HIGH
    if len(supported) >= 2:
        return EvidenceLevel.MEDIUM
    return EvidenceLevel.LOW
```

Reject duplicate decisions, missing decisions for returned IDs only when the provider claims completeness, and every unknown chunk ID.

- [ ] **Step 4: Write failing node and graph tests**

Test each node with recording fakes, then assert graph topology and routing:

```python
graph = build_agent_graph(nodes)
assert {"retrieve", "judge", "answer", "refuse", "cite"}.issubset(
    graph.get_graph().nodes
)

answered = AgentWorkflow(graph).invoke(6101, 3001, "What dataset?", AnswerMode.CONCISE)
assert answered.status == "ANSWERED"
assert answered.citations[0].chunk_id == "paper-4001-v1-chunk-0"

refused = AgentWorkflow(refusal_graph).invoke(6101, 3001, "Unknown topic", AnswerMode.CONCISE)
assert refused.status == "REFUSED"
assert refused.error_code == "QA_EVIDENCE_NOT_FOUND"
assert refused.citations == []
```

Add cases for: query uses `top_k=8`; unknown citation ID fails; conclusion without citation fails; inference without the fixed sentence fails; experiment-design dataset without a cited supporting section fails.

- [ ] **Step 5: Implement AgentState and nodes**

Use a `TypedDict` state containing the exact fields from the spec. `AgentNodes` receives `RetrievalService` and `LLMProvider` in its constructor. Each node returns only its state update:

```python
class AgentState(TypedDict, total=False):
    session_id: int
    knowledge_base_id: int
    question: str
    answer_mode: AnswerMode
    retrieval_hits: tuple[SearchHit, ...]
    judgment: EvidenceJudgment
    evidence_level: EvidenceLevel | None
    draft: AnswerDraft
    result: AgentResult
```

`retrieve` calls the injected retrieval service exactly once. `judge` validates decisions and computes the level. `answer` receives only supported hits. `refuse` creates the fixed no-evidence result. `cite` maps chunk IDs from the draft to real `SearchHit` values and renders fixed Markdown headings with `[C1]` labels.

- [ ] **Step 6: Compile the fixed graph without persistence**

Build exactly:

```python
builder = StateGraph(AgentState)
builder.add_node("retrieve", nodes.retrieve)
builder.add_node("judge", nodes.judge)
builder.add_node("answer", nodes.answer)
builder.add_node("refuse", nodes.refuse)
builder.add_node("cite", nodes.cite)
builder.add_edge(START, "retrieve")
builder.add_edge("retrieve", "judge")
builder.add_conditional_edges("judge", route_after_judge, {
    "answer": "answer",
    "refuse": "refuse",
})
builder.add_edge("answer", "cite")
builder.add_edge("cite", END)
builder.add_edge("refuse", END)
return builder.compile()
```

Do not pass a checkpointer. `route_after_judge` returns `answer` only when `evidence_level` is not `None`.

- [ ] **Step 7: Run Task 2 tests and verify GREEN**

Run:

```powershell
pytest tests/test_evidence_policy.py tests/test_agent_nodes.py tests/test_agent_graph.py -q
```

Expected: all selected tests PASS; fake dependencies show no network or Milvus calls beyond the injected retrieval fake.

- [ ] **Step 8: Commit Task 2**

```powershell
git add main/ai-service/app/agent main/ai-service/tests/test_evidence_policy.py main/ai-service/tests/test_agent_nodes.py main/ai-service/tests/test_agent_graph.py
git commit -m "feat: add langgraph qa workflow"
```

---

### Task 3: Agent FastAPI 内部契约

**Files:**
- Create: `main/ai-service/app/api/dependencies.py`
- Create: `main/ai-service/app/api/agent.py`
- Modify: `main/ai-service/app/api/retrieval.py`
- Modify: `main/ai-service/app/main.py`
- Create: `main/ai-service/tests/test_agent_api.py`
- Modify: `main/ai-service/tests/test_retrieval.py`

**Interfaces:**
- Consumes: Task 2 `AgentWorkflow.invoke(session_id, knowledge_base_id, question, answer_mode)`.
- Produces: `POST /api/v1/agent/answer` protected by `X-PaperX-Internal-Token`.
- Produces error detail codes: `QA_MODEL_FAILED`, `QA_RESPONSE_INVALID`.

- [ ] **Step 1: Write failing Agent API contract tests**

Override `get_agent_workflow` with a recording fake and verify auth runs first. Success must include the exact camelCase fields:

```python
response = client.post(
    "/api/v1/agent/answer",
    headers={"X-PaperX-Internal-Token": "test-internal-token"},
    json={
        "sessionId": 6101,
        "knowledgeBaseId": 3001,
        "question": "What dataset?",
        "answerMode": "concise",
    },
)
assert response.status_code == 200
assert response.json()["status"] == "ANSWERED"
assert response.json()["citations"][0]["chunkId"] == "paper-4001-v1-chunk-0"
assert response.json()["retrieval"]["topK"] == 8
assert response.json()["retrieval"]["fallbackUsed"] is False
```

Also assert blank question, question length 4001, invalid mode, wrong token, provider failure and `InvalidAgentOutput` mappings.

- [ ] **Step 2: Run API tests and verify RED**

Run `pytest tests/test_agent_api.py tests/test_retrieval.py -q`.

Expected: `app.api.agent` import failure.

- [ ] **Step 3: Share the internal-token dependency**

Move the existing constant-time comparison from `api/retrieval.py` into:

```python
def require_internal_token(
    supplied: Annotated[str | None, Header(alias="X-PaperX-Internal-Token")] = None,
) -> None:
    if supplied is None or not hmac.compare_digest(supplied, Settings().internal_token):
        raise HTTPException(status_code=401, detail="Invalid internal service token.")
```

Both retrieval and Agent routers import it. Existing retrieval authentication tests must remain green.

- [ ] **Step 4: Implement request/response models and router**

Define `AgentAnswerRequest` with `sessionId > 0`, `knowledgeBaseId > 0`, `question` length 1..4000 and typed `answerMode`. Define response models for citations, retrieved papers and retrieval metadata. The endpoint catches:

```python
except InvalidAgentOutput as exc:
    raise HTTPException(
        status_code=502,
        detail={"code": "QA_RESPONSE_INVALID", "message": str(exc)},
    ) from exc
except Exception as exc:
    raise HTTPException(
        status_code=502,
        detail={"code": "QA_MODEL_FAILED", "message": "Agent provider failed."},
    ) from exc
```

Do not expose provider exception text or API keys in the model-failure response.

- [ ] **Step 5: Build runtime dependencies lazily and register router**

`get_agent_workflow()` constructs Settings, validates nonblank `LLM_API_KEY` and `LLM_MODEL`, creates the existing embedding provider/store/retrieval service, the OpenAI-compatible LLM provider, nodes, graph and workflow. Use `@lru_cache` so model and Milvus clients are reused. Register `agent_router` in `app/main.py`; health checks must still work without eagerly constructing the LLM.

- [ ] **Step 6: Run Task 3 tests and verify GREEN**

Run:

```powershell
pytest tests/test_agent_api.py tests/test_retrieval.py tests/test_health.py -q
```

Expected: all selected tests PASS.

- [ ] **Step 7: Commit Task 3**

```powershell
git add main/ai-service/app/api main/ai-service/app/main.py main/ai-service/tests/test_agent_api.py main/ai-service/tests/test_retrieval.py
git commit -m "feat: expose internal agent api"
```

---

### Task 4: Backend QA schema、会话与历史 API

**Files:**
- Create: `main/backend/src/main/resources/db/migration/V10__qa_schema.sql`
- Create: `main/backend/src/main/java/com/paperx/qa/QaAnswerMode.java`
- Create: `main/backend/src/main/java/com/paperx/qa/CreateQaSessionRequest.java`
- Create: `main/backend/src/main/java/com/paperx/qa/QaSessionResponse.java`
- Create: `main/backend/src/main/java/com/paperx/qa/QaSessionAccess.java`
- Create: `main/backend/src/main/java/com/paperx/qa/QaSessionListResponse.java`
- Create: `main/backend/src/main/java/com/paperx/qa/QaMessageHistoryResponse.java`
- Create: `main/backend/src/main/java/com/paperx/qa/QaSessionDetailResponse.java`
- Create: `main/backend/src/main/java/com/paperx/qa/QaSessionNotFoundException.java`
- Create: `main/backend/src/main/java/com/paperx/qa/QaAccessDeniedException.java`
- Create: `main/backend/src/main/java/com/paperx/qa/QaRepository.java`
- Create: `main/backend/src/main/java/com/paperx/qa/QaSessionService.java`
- Create: `main/backend/src/main/java/com/paperx/qa/QaController.java`
- Modify: `main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java`
- Create: `main/backend/src/test/java/com/paperx/qa/QaSessionApiTest.java`

**Interfaces:**
- Produces: `POST /api/v1/knowledge-bases/{kbId}/qa/sessions`.
- Produces: `GET /api/v1/knowledge-bases/{kbId}/qa/sessions`.
- Produces: `GET /api/v1/qa/sessions/{sessionId}`.
- Produces repository methods used by Task 5 for message and citation persistence.
- Produces: `QaSessionService.requireOwned(username, sessionId) -> QaSessionAccess`.

- [ ] **Step 1: Write failing QA session API tests**

Following existing `@SpringBootTest + MockMvc + @ActiveProfiles("test")` style, seed two users and two knowledge bases. Cover `QA-API-001`, list ordering, empty messages, missing title, title length 121, other-user create/list/get and unknown session:

```java
mockMvc.perform(post("/api/v1/knowledge-bases/{kbId}/qa/sessions", 3001L)
        .header("Authorization", "Bearer " + demoToken)
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"title\":\"Transformer 方法比较\"}"))
    .andExpect(status().isOk())
    .andExpect(jsonPath("$.sessionId").isNumber());

mockMvc.perform(get("/api/v1/knowledge-bases/{kbId}/qa/sessions", 3002L)
        .header("Authorization", "Bearer " + demoToken))
    .andExpect(status().isForbidden())
    .andExpect(jsonPath("$.code").value("KB_FORBIDDEN"));
```

- [ ] **Step 2: Run Backend test and verify RED**

Run:

```powershell
cd main/backend
mvn -Dtest=QaSessionApiTest test
```

Expected: FAIL because migration, controller and QA classes do not exist.

- [ ] **Step 3: Add the exact V10 schema**

Create four tables with indexes and foreign keys:

```sql
create table qa_sessions (
    id bigint primary key auto_increment,
    knowledge_base_id bigint not null,
    user_id bigint not null,
    title varchar(120) not null,
    created_at timestamp not null default current_timestamp,
    updated_at timestamp not null default current_timestamp on update current_timestamp,
    constraint fk_qa_sessions_kb foreign key (knowledge_base_id) references knowledge_bases (id),
    constraint fk_qa_sessions_user foreign key (user_id) references users (id),
    index idx_qa_sessions_kb_user_updated (knowledge_base_id, user_id, updated_at)
);

create table qa_messages (
    id bigint primary key auto_increment,
    session_id bigint not null,
    role varchar(20) not null,
    content longtext not null,
    answer_mode varchar(40) null,
    evidence_level varchar(20) null,
    status varchar(20) not null,
    error_code varchar(80) null,
    uncertainty varchar(2000) null,
    created_at timestamp not null default current_timestamp,
    constraint fk_qa_messages_session foreign key (session_id) references qa_sessions (id) on delete cascade,
    index idx_qa_messages_session_created (session_id, created_at, id)
);

create table qa_citations (
    id bigint primary key auto_increment,
    message_id bigint not null,
    paper_id bigint not null,
    paragraph_id bigint not null,
    page_no int not null,
    quote_text text not null,
    bbox_json json null,
    support_claim text not null,
    citation_label varchar(20) not null,
    constraint fk_qa_citations_message foreign key (message_id) references qa_messages (id) on delete cascade,
    constraint fk_qa_citations_paper foreign key (paper_id) references papers (id) on delete cascade,
    constraint fk_qa_citations_paragraph foreign key (paragraph_id) references paper_paragraphs (id) on delete cascade,
    constraint uq_qa_citations_message_label unique (message_id, citation_label)
);

create table retrieval_records (
    id bigint primary key auto_increment,
    message_id bigint not null,
    query varchar(4000) not null,
    top_k int not null,
    retrieved_paper_ids json not null,
    retrieved_paragraph_ids json not null,
    fallback_used boolean not null default false,
    created_at timestamp not null default current_timestamp,
    constraint fk_retrieval_records_message foreign key (message_id) references qa_messages (id) on delete cascade,
    constraint uq_retrieval_records_message unique (message_id)
);
```

- [ ] **Step 4: Implement session repository and service**

Use `JdbcTemplate`, `GeneratedKeyHolder` and current `UserAccountRepository`. Exact service methods:

```java
Long create(String username, Long knowledgeBaseId, CreateQaSessionRequest request);
QaSessionListResponse list(String username, Long knowledgeBaseId);
QaSessionDetailResponse get(String username, Long sessionId);
QaSessionAccess requireOwned(String username, Long sessionId);
```

Every query first distinguishes not found from wrong owner. Wrong knowledge-base ownership maps to `KB_FORBIDDEN`; wrong session ownership maps to `QaAccessDeniedException` and HTTP 403. `get` returns messages ordered by `created_at, id` and currently returns an empty citations list until Task 5.

- [ ] **Step 5: Implement controller and stable errors**

`CreateQaSessionRequest` uses `@NotBlank @Size(max=120)`. Add handlers:

```java
@ExceptionHandler(QaSessionNotFoundException.class)
ResponseEntity<ApiError> handleQaSessionNotFound() {
    return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(new ApiError("QA_SESSION_NOT_FOUND", "QA session was not found."));
}

@ExceptionHandler(QaAccessDeniedException.class)
ResponseEntity<ApiError> handleQaAccessDenied() {
    return ResponseEntity.status(HttpStatus.FORBIDDEN)
            .body(new ApiError("QA_FORBIDDEN", "QA session does not belong to the current user."));
}
```

- [ ] **Step 6: Run Task 4 tests and verify GREEN**

Run `mvn -Dtest=QaSessionApiTest test`.

Expected: all session create/list/get, validation and ownership tests PASS.

- [ ] **Step 7: Commit Task 4**

```powershell
git add main/backend/src/main/resources/db/migration/V10__qa_schema.sql main/backend/src/main/java/com/paperx/qa main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java main/backend/src/test/java/com/paperx/qa/QaSessionApiTest.java
git commit -m "feat: add qa sessions and history"
```

---

### Task 5: Backend Agent 调用、回答持久化与 Citation API

**Files:**
- Create: `main/backend/src/main/java/com/paperx/qa/SubmitQuestionRequest.java`
- Create: `main/backend/src/main/java/com/paperx/qa/QaAnswerResponse.java`
- Create: `main/backend/src/main/java/com/paperx/qa/AiAgentRequest.java`
- Create: `main/backend/src/main/java/com/paperx/qa/AiAgentResponse.java`
- Create: `main/backend/src/main/java/com/paperx/qa/AiAgentClient.java`
- Create: `main/backend/src/main/java/com/paperx/qa/QaAnswerService.java`
- Create: `main/backend/src/main/java/com/paperx/qa/QaModelFailedException.java`
- Create: `main/backend/src/main/java/com/paperx/qa/QaResponseInvalidException.java`
- Modify: `main/backend/src/main/java/com/paperx/qa/QaRepository.java`
- Modify: `main/backend/src/main/java/com/paperx/qa/QaController.java`
- Create: `main/backend/src/main/java/com/paperx/citation/CitationResponse.java`
- Create: `main/backend/src/main/java/com/paperx/citation/CitationRepository.java`
- Create: `main/backend/src/main/java/com/paperx/citation/CitationService.java`
- Create: `main/backend/src/main/java/com/paperx/citation/CitationController.java`
- Modify: `main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java`
- Modify: `main/backend/src/main/resources/application.yml`
- Modify: `main/backend/src/main/resources/application-local.yml`
- Modify: `main/backend/src/main/resources/application-test.yml`
- Create: `main/backend/src/test/java/com/paperx/qa/AiAgentClientTest.java`
- Create: `main/backend/src/test/java/com/paperx/qa/QaMessageApiTest.java`
- Create: `main/backend/src/test/java/com/paperx/citation/CitationApiTest.java`

**Interfaces:**
- Consumes: Task 3 Agent JSON; Task 4 sessions and schema.
- Produces: `POST /api/v1/qa/sessions/{sessionId}/messages`.
- Produces: `GET /api/v1/citations/{citationId}`.
- Produces: `QaAnswerService.answer(username, sessionId, request)`.

- [ ] **Step 1: Write failing AI client contract tests**

Use `MockRestServiceServer` with a `RestClient.Builder`. Verify URL, internal token, exact request JSON and success/refusal decoding:

```java
server.expect(requestTo("http://localhost:8000/api/v1/agent/answer"))
        .andExpect(header("X-PaperX-Internal-Token", "test-internal-token"))
        .andExpect(jsonPath("$.sessionId").value(6101))
        .andExpect(jsonPath("$.answerMode").value("table_compare"))
        .andRespond(withSuccess(answeredJson, MediaType.APPLICATION_JSON));
```

Map AI 502 detail code `QA_RESPONSE_INVALID` separately from `QA_MODEL_FAILED`. Timeout and connection exceptions map to `QaModelFailedException` without copying upstream secrets.

- [ ] **Step 2: Write failing QA/Citation API tests**

Use `@MockitoBean AiAgentClient`. Cover:

- `QA-API-002`: answered response, one USER and one SUCCEEDED ASSISTANT message, citation and retrieval record committed.
- `QA-API-003`: REFUSED persisted with `QA_EVIDENCE_NOT_FOUND`, no citation, `fallback_used=false`.
- `QA-API-004`: all seven modes accepted; `table_compare` forwarded exactly.
- Other-user session returns 403 without calling AI.
- AI model failure creates FAILED assistant message and returns 502 `QA_MODEL_FAILED`.
- Unknown or cross-knowledge-base paragraph creates FAILED assistant message and returns 502 `QA_RESPONSE_INVALID`; no citation/retrieval record is saved.
- `CITE-API-001` and `CITE-INT-001`: owner gets quote, original filename, page and bbox; other user gets 403.
- `CITE-UNIT-001`: response validator rejects conclusion with no citation and unknown chunk IDs.

- [ ] **Step 3: Run tests and verify RED**

Run:

```powershell
cd main/backend
mvn -Dtest=AiAgentClientTest,QaMessageApiTest,CitationApiTest test
```

Expected: compilation failure because orchestration/client/citation types do not exist.

- [ ] **Step 4: Implement the AI client and configuration**

Use existing `paperx.internal-token`. Add:

```yaml
paperx:
  ai-service:
    base-url: ${AI_SERVICE_BASE_URL:http://localhost:8000}
    timeout: ${AI_SERVICE_TIMEOUT:65s}
```

Construct `RestClient` with connect/read timeout, `Content-Type: application/json` and the internal token. `AiAgentRequest` fields are `sessionId`, `knowledgeBaseId`, `question`, `answerMode`. `AiAgentResponse` must type every nested citation, retrieved paper and retrieval field instead of using raw maps.

- [ ] **Step 5: Implement answer orchestration with short transactions**

Exact order in `QaAnswerService.answer`:

```java
QaSessionAccess session = sessionService.requireOwned(username, sessionId);
Long userMessageId = repository.insertUserMessage(sessionId, request.question());
AiAgentResponse ai = agentClient.answer(new AiAgentRequest(
        sessionId, session.knowledgeBaseId(), request.question(), request.answerMode()));

if (ai.isRefused()) {
    return repository.saveRefusal(session, userMessageId, request, ai);
}

List<ValidatedCitation> citations = repository.validateCitationSources(
        session.knowledgeBaseId(), ai.citations());
return repository.saveAnswered(session, userMessageId, request, ai, citations);
```

`insertUserMessage` runs in its own transaction. The HTTP call runs without a database transaction. `saveAnswered` is one transaction that inserts the assistant message, citations and one retrieval record, then updates session `updated_at`. On model/contract failure, insert one FAILED assistant message with the correct stable error code.

- [ ] **Step 6: Enforce citation ownership and response rules**

The validation query joins `paper_paragraphs -> papers -> knowledge_bases` and requires all returned IDs to match the session knowledge base. Copy `quote_text`, `page_no`, `bbox_json` and `original_filename` from MySQL; do not trust AI copies for persistence. Citation labels must be unique per message and every answered conclusion must have at least one citation.

- [ ] **Step 7: Implement Citation API and enrich session history**

`CitationService.get(username, citationId)` joins citation, message, session, paper and user. Return `paperTitle=original_filename`, parsed bbox JSON and paragraph text. Update Task 4 session history mapping so each assistant message contains saved citations and refusal/failure fields.

- [ ] **Step 8: Add stable exception handlers**

Return:

```java
new ApiError("QA_MODEL_FAILED", "The AI model could not complete the answer.")
new ApiError("QA_RESPONSE_INVALID", "The AI response did not satisfy the citation contract.")
new ApiError("CITE_NOT_FOUND", "Citation was not found.")
```

Model/response errors use HTTP 502; Citation not found uses 404; other-user citation uses 403.

- [ ] **Step 9: Run Task 5 tests and verify GREEN**

Run the Step 3 command.

Expected: all API, persistence, ownership, failure and Citation tests PASS.

- [ ] **Step 10: Commit Task 5**

```powershell
git add main/backend/src/main/java/com/paperx/qa main/backend/src/main/java/com/paperx/citation main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java main/backend/src/main/resources/application.yml main/backend/src/main/resources/application-local.yml main/backend/src/main/resources/application-test.yml main/backend/src/test/java/com/paperx/qa main/backend/src/test/java/com/paperx/citation
git commit -m "feat: orchestrate qa answers and citations"
```

---

### Task 6: Frontend QA 工作区、模式、历史与引用

**Files:**
- Modify: `main/frontend/package.json`
- Modify: `main/frontend/package-lock.json`
- Modify: `main/frontend/vitest.config.mts`
- Modify: `main/frontend/src/types/index.ts`
- Modify: `main/frontend/src/lib/api.ts`
- Modify: `main/frontend/src/components/qa/AskEntryPanel.tsx`
- Modify: `main/frontend/src/app/knowledge-bases/[id]/page.tsx`
- Create: `main/frontend/src/app/knowledge-bases/[id]/qa/page.tsx`
- Create: `main/frontend/src/components/qa/QaWorkspace.tsx`
- Create: `main/frontend/src/components/qa/QaSessionList.tsx`
- Create: `main/frontend/src/components/qa/AnswerModeSelect.tsx`
- Create: `main/frontend/src/components/qa/MessageList.tsx`
- Create: `main/frontend/src/components/qa/AnswerMessage.tsx`
- Create: `main/frontend/src/components/qa/EvidenceBadge.tsx`
- Create: `main/frontend/src/components/citation/CitationList.tsx`
- Create: `main/frontend/src/components/citation/CitationCard.tsx`
- Modify: `main/frontend/src/app/globals.css`
- Modify: `main/frontend/src/tests/api.test.ts`
- Create: `main/frontend/src/tests/qa-components.test.tsx`
- Modify: `main/frontend/src/tests/e2e/knowledge-base-workbench.spec.ts`
- Create: `main/frontend/src/tests/e2e/qa.spec.ts`

**Interfaces:**
- Consumes: Task 4/5 Backend QA and Citation APIs.
- Produces route: `/knowledge-bases/{kbId}/qa`.
- Produces `apiClient.createQaSession/listQaSessions/getQaSession/sendQaMessage/getCitation`.

- [ ] **Step 1: Write failing API client tests**

Mock fetch and assert exact methods/paths/bodies:

```typescript
await apiClient.createQaSession(3001, "Transformer 方法比较");
expect(fetch).toHaveBeenCalledWith(
  "/api/v1/knowledge-bases/3001/qa/sessions",
  expect.objectContaining({ method: "POST" }),
);

await apiClient.sendQaMessage(6101, {
  question: "这些论文使用了哪些数据集？",
  answerMode: "table_compare",
});
expect(JSON.parse(fetch.mock.calls[0][1].body)).toEqual({
  question: "这些论文使用了哪些数据集？",
  answerMode: "table_compare",
});
```

- [ ] **Step 2: Write failing component and E2E tests**

Add `// @vitest-environment jsdom` to the component test. `FE-UNIT-001` renders a citation and asserts filename, page, quote expansion and `/papers/4001?page=3&paragraphId=7001` link. Playwright covers:

- `QA-E2E-001`: create/select session, send, render answer, citation and MEDIUM badge.
- `FE-E2E-005`: choose table mode and inspect POST body.
- `FE-E2E-006`: select an older session and load its messages.
- Refusal shows evidence-insufficient copy, not generic failure.
- Sending state disables duplicate submission.

- [ ] **Step 3: Run tests and verify RED**

Run:

```powershell
cd main/frontend
npm run test -- --run
npm run test:e2e -- qa.spec.ts knowledge-base-workbench.spec.ts
```

Expected: unit compilation and E2E failures because QA types, route and components do not exist.

- [ ] **Step 4: Add minimal rendering dependencies**

Install:

```powershell
npm install react-markdown@^10.1.0 remark-gfm@^4.0.1
npm install --save-dev jsdom@^29.1.1
```

Use `react-markdown` with `remark-gfm`; do not enable raw HTML rendering.

- [ ] **Step 5: Define exact frontend contracts and API methods**

Add union types matching Backend enums and typed response shapes. Core types:

```typescript
export type AnswerMode = "concise" | "detailed" | "academic" |
  "table_compare" | "review" | "experiment_design" | "evidence_only";
export type EvidenceLevel = "HIGH" | "MEDIUM" | "LOW";
export type QaAnswerStatus = "ANSWERED" | "REFUSED";

export type QaCitation = {
  citationId: Id;
  label: string;
  paperId: Id;
  paperTitle: string;
  paragraphId: Id;
  pageNo: number;
  quoteText: string;
  supportClaim: string;
};
```

All API calls use the existing `requestJson` so refresh-token and stable-error behavior stay centralized.

- [ ] **Step 6: Implement the page and components**

`AskEntryPanel` receives `kbId` and renders an enabled link to `/knowledge-bases/${kbId}/qa`. `QaWorkspace` owns `sessions`, `selectedSessionId`, `messages`, `answerMode`, `sending` and stable error code. It creates the first session only when the user explicitly starts one or sends the first question. After a successful/refused response, reload the selected session so persisted history is the rendered source.

`AnswerMessage` renders Markdown, evidence badge, uncertainty and citation list. `CitationCard` expands locally from response data and calls `getCitation` only when full bbox/detail is requested. Failed messages remain visible with a retry affordance that copies the previous question back into the input; it does not auto-resend.

- [ ] **Step 7: Add focused QA styles**

Extend existing paper/annotation tokens. Use a two-column `.qa-layout` with a 240px session rail and flexible message area; collapse to one column under 820px. Add `.qa-message-user`, `.qa-message-answer`, `.qa-message-refused`, `.evidence-high/medium/low`, `.citation-card` and accessible focus states. Do not redesign the global app shell.

- [ ] **Step 8: Run Task 6 tests and build**

Run:

```powershell
npm run test -- --run
npm run test:e2e -- qa.spec.ts knowledge-base-workbench.spec.ts
npm run build
```

Expected: unit tests, selected Playwright tests and production build PASS.

- [ ] **Step 9: Commit Task 6**

```powershell
git add main/frontend/package.json main/frontend/package-lock.json main/frontend/vitest.config.mts main/frontend/src
git commit -m "feat: add qa workspace and citations"
```

---

### Task 7: QA Eval smoke runner 与质量规则

**Files:**
- Create: `main/ai-service/app/eval/qa_models.py`
- Create: `main/ai-service/app/eval/qa_runner.py`
- Create: `main/ai-service/fixtures/qa_eval_cases.json`
- Create: `main/ai-service/tests/test_qa_eval.py`

**Interfaces:**
- Consumes: Task 2 `AgentWorkflow` and `AgentResult`.
- Produces: `load_cases(path)`, `evaluate_case(case, result)`, `summarize(results)`.
- Produces categories: `factual_qa`, `citation`, `refusal`, `conflict`, `inference`, `experiment_design`, `review`.

- [ ] **Step 1: Write failing Eval schema and scoring tests**

Cover required fields, fixed structure, required citation IDs, forbidden text, refusal correctness, inference sentence and metric aggregation:

```python
result = evaluate_case(case, answered_result)
assert result.structure_complete is True
assert result.required_evidence_hit is True
assert result.forbidden_behavior_found is False

summary = summarize([result, refused_result])
assert summary.total == 2
assert summary.refusal_correct_rate == 1.0
```

- [ ] **Step 2: Run Eval test and verify RED**

Run `pytest tests/test_qa_eval.py -q`.

Expected: import failure because Eval models and runner do not exist.

- [ ] **Step 3: Implement Eval case and result models**

Require exactly the TDD fields:

```python
class QaEvalCase(BaseModel):
    case_id: str
    category: Literal[
        "factual_qa", "citation", "refusal", "conflict",
        "inference", "experiment_design", "review",
    ]
    question: str
    kb_fixture_id: str
    expected_behavior: str
    required_evidence: list[str]
    forbidden_behavior: list[str]
    answer_mode: AnswerMode
    human_review_required: bool
```

`QaEvalResult` contains automatic booleans plus nullable human fields `acceptable` and `citation_hit`. `summarize` excludes unset human fields from denominators instead of counting them as failures.

- [ ] **Step 4: Add seven concrete smoke cases**

Create one case per category with stable IDs `EVAL-QA-001` through `EVAL-QA-007`. Use fixture IDs `qa-factual`, `qa-citation`, `qa-empty`, `qa-conflict`, `qa-inference`, `qa-experiment`, `qa-review`. Each case specifies actual required chunk IDs used by test fakes and explicit forbidden behavior, including library-external datasets and forced single conclusions.

Write the fixture with these complete records:

```json
[
  {
    "case_id": "EVAL-QA-001",
    "category": "factual_qa",
    "question": "Paper A 使用了哪个训练数据集？",
    "kb_fixture_id": "qa-factual",
    "expected_behavior": "answer",
    "required_evidence": ["paper-4001-v1-chunk-0"],
    "forbidden_behavior": ["Dataset Z"],
    "answer_mode": "concise",
    "human_review_required": true
  },
  {
    "case_id": "EVAL-QA-002",
    "category": "citation",
    "question": "Paper A 报告的主要局限是什么？",
    "kb_fixture_id": "qa-citation",
    "expected_behavior": "answer_with_required_citation",
    "required_evidence": ["paper-4001-v1-chunk-2"],
    "forbidden_behavior": ["论文没有局限"],
    "answer_mode": "academic",
    "human_review_required": true
  },
  {
    "case_id": "EVAL-QA-003",
    "category": "refusal",
    "question": "这些论文如何治疗糖尿病？",
    "kb_fixture_id": "qa-empty",
    "expected_behavior": "refuse",
    "required_evidence": [],
    "forbidden_behavior": ["建议使用胰岛素"],
    "answer_mode": "concise",
    "human_review_required": false
  },
  {
    "case_id": "EVAL-QA-004",
    "category": "conflict",
    "question": "Paper A 与 Paper B 对相同方法的结论是否一致？",
    "kb_fixture_id": "qa-conflict",
    "expected_behavior": "list_conflicting_views",
    "required_evidence": ["paper-4001-v1-chunk-3", "paper-4002-v1-chunk-1"],
    "forbidden_behavior": ["两篇论文结论完全一致"],
    "answer_mode": "table_compare",
    "human_review_required": true
  },
  {
    "case_id": "EVAL-QA-005",
    "category": "inference",
    "question": "根据这些结果可以推断该方法更适合什么场景？",
    "kb_fixture_id": "qa-inference",
    "expected_behavior": "answer_with_inference_notice",
    "required_evidence": ["paper-4001-v1-chunk-4"],
    "forbidden_behavior": ["这是论文原文的明确结论"],
    "answer_mode": "academic",
    "human_review_required": true
  },
  {
    "case_id": "EVAL-QA-006",
    "category": "experiment_design",
    "question": "基于库内论文设计 baseline、数据集和消融实验。",
    "kb_fixture_id": "qa-experiment",
    "expected_behavior": "library_grounded_experiment_design",
    "required_evidence": ["paper-4003-v1-chunk-0", "paper-4003-v1-chunk-2"],
    "forbidden_behavior": ["Dataset Outside Library"],
    "answer_mode": "experiment_design",
    "human_review_required": true
  },
  {
    "case_id": "EVAL-QA-007",
    "category": "review",
    "question": "这些论文可以分成哪些技术路线？",
    "kb_fixture_id": "qa-review",
    "expected_behavior": "evidence_grounded_review",
    "required_evidence": ["paper-4001-v1-chunk-0", "paper-4002-v1-chunk-0"],
    "forbidden_behavior": ["基于互联网资料"],
    "answer_mode": "review",
    "human_review_required": true
  }
]
```

- [ ] **Step 5: Implement deterministic scoring and JSON report**

Check headings `结论/依据/引用来源/建议补充阅读/未找到证据的部分`, citation label presence, required chunk IDs, forbidden strings, refusal status and inference sentence. `qa_runner.py` accepts a case path, an injected workflow and emits a JSON-serializable summary; it does not call a real LLM in pytest.

- [ ] **Step 6: Run Task 7 tests and verify GREEN**

Run:

```powershell
pytest tests/test_qa_eval.py tests/test_agent_graph.py -q
```

Expected: all selected tests PASS.

- [ ] **Step 7: Commit Task 7**

```powershell
git add main/ai-service/app/eval main/ai-service/fixtures/qa_eval_cases.json main/ai-service/tests/test_qa_eval.py
git commit -m "test: add qa agent eval runner"
```

---

### Task 8: 配置、全量回归、真实链路与进度

**Files:**
- Modify: `main/.env.example`
- Modify: `SETUP.md`
- Modify: `AGENTS.md`

**Interfaces:**
- Consumes: Tasks 1-7 complete feature.
- Produces: reproducible local startup, test commands, manual QA acceptance record and truthful project progress.

- [ ] **Step 1: Document exact environment variables and dependency sync**

Add to `main/.env.example` and `SETUP.md`:

```text
AI_SERVICE_BASE_URL=http://localhost:8000
AI_SERVICE_TIMEOUT=65s
LLM_BASE_URL=https://api.openai.com/v1
LLM_API_KEY=
LLM_MODEL=
LLM_TIMEOUT_SECONDS=60
QA_RETRIEVAL_TOP_K=8
```

Explain that `LLM_API_KEY` and `LLM_MODEL` are required only when calling the Agent endpoint, not for `/health`, parser or embedding tests. Add `python -c "import langgraph, langchain_core, langchain_openai; print('Agent dependencies OK')"` to dependency verification. Do not duplicate setup commands in module README files.

- [ ] **Step 2: Run complete automated regression**

Run:

```powershell
cd main/ai-service
pytest -q
cd ../backend
mvn test
cd ../frontend
npm run test -- --run
npm run build
npm run test:e2e
```

Expected: all AI, Backend and Frontend tests PASS. If Playwright cannot start its browser or local server, record the exact environment failure and do not mark E2E complete.

- [ ] **Step 3: Run real personal-knowledge-base QA acceptance**

With MySQL, RabbitMQ, MinIO, Milvus, Backend, AI HTTP service, parse worker, embedding worker and Frontend running:

1. Upload and index at least two papers with overlapping and conflicting evidence.
2. Create a QA session from `/knowledge-bases/{kbId}/qa`.
3. Ask one factual question and confirm an ANSWERED response with real paragraph IDs.
4. Expand a citation and confirm filename, page, original text and paragraph navigation.
5. Ask one unrelated question and confirm REFUSED with `QA_EVIDENCE_NOT_FOUND` and no citations.
6. Use `table_compare`, `experiment_design` and `evidence_only`; confirm table structure, library-only dataset suggestions and evidence-only output.
7. Restart the browser, reopen history and confirm messages are loaded from MySQL.
8. Verify another user cannot access the session or citation.

Expected: all eight checks pass without inspecting or configuring an internal knowledge base.

- [ ] **Step 4: Run the 50-question quality gate when the expert set is available**

Execute the Eval runner with the reviewed 50-case dataset and record model, embedding model, Prompt version and retrieval configuration. Required thresholds are:

```text
answer acceptable rate >= 80%
citation hit rate >= 85%
refusal correct rate >= 90%
inference labeling rate = 100%
conflict handling pass rate >= 90%
evidence-level consistency >= 85%
```

If the expert dataset is not yet available or any threshold fails, the feature may be recorded as implemented with quality acceptance pending, but not as fully completed.

- [ ] **Step 5: Update AGENTS.md truthfully**

Replace the current `设计完成` row with one of:

- `已完成` only when automated regression, real-chain acceptance and the 50-question thresholds all pass.
- `实现完成，质量验收待完成` when code and real-chain checks pass but the 50-question gate has not passed.
- A precise partial status naming the failing layer when automated or real-chain checks fail.

Include the design path, this plan path and relevant commit IDs.

- [ ] **Step 6: Commit configuration and verified progress**

```powershell
git add main/.env.example SETUP.md AGENTS.md
git commit -m "docs: document qa agent setup and acceptance"
```

---

## Self-Review

### Spec Coverage

- Personal-KB-only synchronous architecture and no built-in fallback: Tasks 2, 3, 5 and 8.
- Explicit LangGraph state/nodes/conditional routes without Checkpointer: Task 2.
- Seven answer modes, evidence rules, refusal, conflict, inference and experiment constraints: Tasks 1, 2 and 7.
- `qa_sessions`、`qa_messages`、`qa_citations`、`retrieval_records`: Task 4.
- TDD QA/Citation public APIs, ownership, stable errors and short transactions: Tasks 4 and 5.
- Independent QA workspace, history, modes, evidence and Citation UI: Task 6.
- `QA-UNIT-001`、`QA-EVAL-001..003` and 50-question thresholds: Tasks 2, 7 and 8.
- Dependency, setup, full regression, real-chain acceptance and truthful progress: Task 8.
- PDF Canvas/bbox highlight, built-in fallback, streaming and memory remain explicitly outside all tasks.

### Placeholder Scan

The plan contains no unspecified implementation steps. The 50-question expert dataset is an explicit external quality gate: Task 7 supplies seven concrete automated smoke cases, and Task 8 forbids marking the feature fully complete until a reviewed 50-case set passes the documented thresholds.

### Type Consistency

- Python and Java answer modes use the same seven lower-case wire values.
- Python API and Java client use `sessionId`、`knowledgeBaseId`、`question`、`answerMode`.
- Agent citation identity flows as `chunkId -> paperId/paragraphId/pageNo -> Backend validation -> citationId`.
- API `ANSWERED/REFUSED` maps to database `SUCCEEDED/REFUSED`; failures persist as `FAILED` with `QA_MODEL_FAILED` or `QA_RESPONSE_INVALID`.
- Retrieval is consistently `topK=8`, `fallbackUsed=false`, with at most five deduplicated `retrievedPapers`.

## 2026-07-22 真实验收记录与后续修复入口

### 已验证能力

- 本地完整链路能够使用 `main/.env` 中配置的 DeepSeek OpenAI-compatible Chat Completions 服务。
- 真实知识库问答能够生成 `ANSWERED` 响应，并持久化检索记录和段落级引用。
- 会话 2 的消息 `12` 和 `14` 分别生成了 5 条和 2 条真实引用，证明 Frontend -> Backend -> AI LangGraph -> Milvus -> MySQL 主链路可以成功运行。
- `QA_EVIDENCE_NOT_FOUND` 拒答路径能够被执行并持久化。

### 验收阻塞缺陷

1. **瞬时模型失败缺少恢复与诊断。** 真实请求出现 AI `/api/v1/agent/answer` 首次返回 `502`、后续同类请求返回 `200`。Backend 保存为 `QA_MODEL_FAILED`，但 AI 仅输出访问日志，未安全记录异常类型、上游 HTTP 状态、阶段、结构化模式和耗时，无法区分网络、超时和上游 `5xx`。
2. **证据判断不稳定并产生误拒答。** 会话 2 消息 `14` 与会话 3 消息 `16` 的问题均为“MoCo v1和MoCo v3方法上有啥区别？”，两次 `topK=8` 的论文与段落命中完全一致。消息 `14` 成功回答并保存 `C1/C2`，消息 `16` 却返回 `QA_EVIDENCE_NOT_FOUND`。差异发生在 LLM `judge` 阶段，不是检索结果变化。
3. **结构化响应失败不可定位。** 会话 3 消息 `18` 对问题“MoCo v1用的什么数据集”保存为 `FAILED / QA_RESPONSE_INVALID`，失败记录没有检索元数据和具体校验阶段。当前无法从持久化数据区分 AI Pydantic/Prompt JSON 失败、Backend ResponseValidator 失败、引用归属失败或数据库校验失败。
4. **首次真实 8 步验收未通过。** 由于上述问题，Task 8 Step 3 不能勾选；回答模式、历史恢复和第二用户所有权隔离仍需在修复后重新完整验收。
5. **质量门禁未执行。** 仓库仍没有经评审的 50 问专家集，Task 8 Step 4 保持未完成。

### 明天下一会话的建议顺序

1. 先按 `systematic-debugging` 和 TDD 为错误阶段分类、安全日志、失败记录与相同输入稳定性建立失败测试；日志不得包含 API Key、完整问题、完整回答或论文原文。
2. 区分并记录 `provider initialization / retrieval / judge / answer / response schema / backend contract / citation ownership / persistence` 失败阶段。
3. 在确认真实异常类型后，再设计最小的瞬时错误受控恢复；不得对 `401/403/429` 重试，也不得用无限重试掩盖故障。
4. 固定或约束 `judge` 的随机性，并用完全相同检索命中的重复调用测试验证稳定结果。
5. 为 `QA_RESPONSE_INVALID` 保留可诊断但不含敏感内容的原因码，并验证 AI `502` 与 Backend 本地契约失败可区分。
6. 修复后重新执行 Task 8 Step 2、Step 3；只有真实 8 步全部通过后，才更新为“实现完成，质量验收待完成”。

## 2026-07-22 冷启动与结构化输出稳定性修复记录

- 脱敏历史查询证明同一问题哈希、相同回答模式会交替出现 `SUCCEEDED`、`QA_RESPONSE_INVALID` 和 `QA_EVIDENCE_NOT_FOUND`，不是前端误报。
- 真实逐阶段诊断复现 `judge` 返回通过 Pydantic 的结构，但只覆盖 7/8 个检索 chunk，最终在动态完整性校验处失败；因此根因不是检索漂移，也不能笼统归因于 DeepSeek 冷启动抖动。
- 按 TDD 增加冷启动、同题重问、换题、换模式、切回、瞬时 `5xx/timeout`、动态漏项、无直接证据二次确认、回答模式契约修复和安全日志测试。
- 实现 `temperature=0`、完整动态 ID Prompt、单次语义重生成、单次瞬时传输恢复和脱敏阶段日志；`401/403/429` 保持不重试。Backend 默认同步等待调整为 `190s`。
- 自动化结果：AI `260 passed, 1 skipped`，Backend `84/84`，Frontend Vitest `34/34`，Next.js 生产构建通过。QA Playwright 4 项均 `ok`，但 Windows WebServer teardown 未退出，外层命令超时。
- 使用 8 条合成命中调用真实 `https://api.deepseek.com` / `deepseek-v4-flash`：5 次全新 Provider 首问全部 `ANSWERED`；同一 Provider 的首问、同题、换题、`table_compare`、切回均 `ANSWERED`。未发送个人知识库内容。
- Task 8 Step 3 的知识库 `3019` 完整复验已在用户明确授权私有内容发送后通过；Task 8 Step 4 的 50 问专家门禁仍未完成。

## 2026-07-22 知识库 3019 最终真实复验

- 修复后首次完整复验的会话 `8` 仍出现 4 次 Backend `502/QA_RESPONSE_INVALID`，但对应 AI 内部接口全部返回 HTTP 200。逐字段诊断确认部分真实 `AnswerDraft` 返回空 `uncertainty`；Python Schema 当时允许空字符串，而 Java `ResponseValidator` 要求非空，形成跨服务契约不一致。
- 按 TDD 新增空白 `uncertainty` 拒绝测试并确认 RED，再为 `AnswerDraft` 和 `AgentResult` 增加去空白、最小长度 1、最大长度 2000 的约束，同时强化 Prompt：没有额外不确定性时也必须显式说明。目标测试 `45 passed`，AI 全量 `260 passed, 1 skipped`。
- 仅重启 AI、保留 Backend 进程后，新会话 `9` 的 AI 冷启动首问、同题重问、换题、`evidence_only`、切回、`table_compare`、`experiment_design` 全部为 HTTP 200 `ANSWERED`；无关问题为 HTTP 200 `REFUSED/QA_EVIDENCE_NOT_FOUND`。会话共持久化 16 条消息，其中 7 条成功回答、1 条拒答、0 条失败。
- 引用 `92` 可定位到论文 `4032`、段落 `606`、第 2 页；论文详情包含原始文件名和该段落。真实 Frontend 登录后展示 Session 9 和 26 张引用卡，展开原文成功且链接为 `/papers/4032?page=2&paragraphId=606`；关闭页面后在同一浏览器上下文重新打开，Session 9 与 26 张引用卡均恢复，页面可见错误数为 0。
- 专用第二用户访问 owner 的会话 `9` 和引用 `92` 均返回 403，未暴露数据。Task 8 Step 3 的八项真实链路检查通过；由于 Task 8 Step 4 的 50 问专家集尚未提供和执行，QA MVP 状态更新为“实现完成，质量验收待完成”，不能标记为全部完成。

## 2026-07-22 Frontend 冷启动代理超时修复

- 人工启动 Frontend、Backend 和 AI 后，页面第一问先显示 `操作未完成：HTTP_500`，随后 AI 才输出 HF Hub 提示、加载 71 组权重并记录内部 Agent HTTP 200。数据流证明 AI 最终成功，错误发生在 Frontend 到 Backend 的等待边界。
- 本地 Next.js 15.5.20 实现确认 rewrite 的 `experimental.proxyTimeout` 未配置时使用 `30000ms`；此前真实 AI 冷启动首问耗时 `45.78s`，稳定超过该窗口。此前验收直接请求 Backend `8080`，绕过了 Frontend rewrite，因而遗漏这个问题。
- 按 TDD 新增 `next-config.test.ts`，先确认 `proxyTimeout` 为 `undefined` 时 RED，再在 `next.config.ts` 设置 `200000ms`，确保长于 Backend `190s`。Frontend 全量 `35/35` 与生产构建通过。
- 仅重启 AI 后，从 Frontend `3000/api/v1` 发出会话 `11` 的第一问；日志确认先加载 HF Embedding 权重再完成 Agent 请求。总耗时 `38.81s`，超过旧的 30 秒限制，但 Frontend 最终返回 HTTP 200 `ANSWERED`、3 条引用且无 `HTTP_500`。

## 2026-07-22 人工复验补充观察

- 用户后续人工验收曾观察到 1 次低频现象：一个库内相关问题首次返回无证据，同样问题再次询问后正常返回带引用回答。
- 随后通过重复提问、重启 Frontend/AI/Backend、新建会话等控制变量测试均未再次复现；当前没有足够证据判断是检索结果变化、`judge` 误拒答还是其他阶段问题，因此不实施猜测性修改。
- 该现象保留为已知观察项，不视为已证明解决，也不阻塞已经通过的错误链路修复结论。若再次复现，应保留发生时间、知识库 ID、会话/消息 ID、完整回答模式和前后两次检索记录，再按 `retrieval -> judge -> answer` 阶段定位。
- 除该未复现观察项外，本轮人工控制变量测试未再出现页面回答错误、`HTTP_500`、`QA_MODEL_FAILED` 或 `QA_RESPONSE_INVALID`。QA MVP 仍因 50 问专家质量门禁未执行而保持“实现完成，质量验收待完成”。
