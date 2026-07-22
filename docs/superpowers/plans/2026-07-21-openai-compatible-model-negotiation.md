# OpenAI-compatible Model Negotiation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the existing PaperX `LLMProvider` work with any OpenAI-compatible Chat Completions endpoint by negotiating structured-output methods and falling back to validated prompt JSON without provider-specific branches.

**Architecture:** Keep LangGraph, Agent schemas, API contracts, and configuration unchanged. Extend only `OpenAICompatibleLLMProvider` with an ordered `json_schema -> function_calling -> json_mode -> prompt_json` strategy, cache the successful mode in the Provider instance, and always validate the result with the existing Pydantic schema.

**Tech Stack:** Python 3.11、FastAPI、Pydantic 2、LangChain Core、langchain-openai、pytest、standard-library `json`

## Global Constraints

- Follow `docs/superpowers/specs/2026-07-21-openai-compatible-model-negotiation-design.md` and the QA contracts in `docs/superpowers/specs/2026-07-20-qa-agent-mvp-design.md`.
- Do not inspect `base_url`, model names, domains, or provider names to select behavior.
- Do not add dependencies, database migrations, frontend pages, provider registries, or new top-level modules.
- Keep existing `LLM_BASE_URL`、`LLM_API_KEY`、`LLM_MODEL`、`LLM_TIMEOUT_SECONDS` configuration unchanged.
- Only `400/422`, structured parser failures, JSON decode failures, and Pydantic validation failures may trigger mode fallback.
- `401/403` and `429` must propagate immediately. Connection errors, timeouts, `408` and `5xx` may retry the same structured operation once after 1.5 seconds; they must not trigger output-mode fallback.
- Every returned judgment or answer must pass the existing Pydantic Schema and downstream citation validation.
- Automated tests must use fake models and must not access a real LLM.
- Write and run each failing test before changing production code.

## File Map

- Modify `main/ai-service/app/agent/provider.py`: mode ordering, compatibility classification, instance cache, JSON-mode schema instruction, prompt-JSON parsing.
- Modify `main/ai-service/tests/test_llm_provider.py`: deterministic fake Chat Model and Provider negotiation tests.
- Modify `SETUP.md`: document automatic capability negotiation and the minimum compatible endpoint contract.
- Modify `AGENTS.md`: record tested implementation status without overstating real-model acceptance.

---

### Task 1: Structured-output negotiation and cache

**Files:**
- Modify: `main/ai-service/tests/test_llm_provider.py`
- Modify: `main/ai-service/app/agent/provider.py`

**Interfaces:**
- Consumes: existing `OpenAICompatibleLLMProvider._structured_output(schema, messages)` calls from `judge` and `answer`.
- Produces: `STRUCTURED_OUTPUT_METHODS: tuple[str, ...]`, Provider field `_structured_output_method: str | None`, helper `_can_try_next_mode(exc: Exception) -> bool`.
- Preserves: `LLMProvider.judge(...) -> EvidenceJudgment` and `LLMProvider.answer(...) -> AnswerDraft`.

- [ ] **Step 1: Extend the fake model so tests can observe methods and call counts**

Replace the current one-object structured fake with a fake whose structured runnable records the requested method without touching production APIs:

```python
class FakeStatusError(Exception):
    def __init__(self, status_code: int) -> None:
        super().__init__(f"HTTP {status_code}")
        self.status_code = status_code


class FakeStructuredRunnable:
    def __init__(self, owner: "NegotiatingChatModel", method: str) -> None:
        self.owner = owner
        self.method = method

    def invoke(self, messages: object) -> object:
        assert messages
        self.owner.invocations.append(self.method)
        result = self.owner.results[self.method]
        if isinstance(result, Exception):
            raise result
        return result


class NegotiatingChatModel:
    def __init__(self, results: dict[str, object]) -> None:
        self.results = results
        self.requested_methods: list[str] = []
        self.invocations: list[str] = []

    def with_structured_output(
        self, schema: type[object], *, method: str
    ) -> FakeStructuredRunnable:
        assert schema
        self.requested_methods.append(method)
        return FakeStructuredRunnable(self, method)
```

Keep `FakeStructuredChatModel` for the existing contract test, but change its signature to accept and record the explicit method:

```python
def __init__(self) -> None:
    self.schemas: list[type[object]] = []
    self.methods: list[str] = []
    self.schema: type[object] | None = None


def with_structured_output(
    self, schema: type[object], *, method: str
) -> "FakeStructuredChatModel":
    self.schemas.append(schema)
    self.methods.append(method)
    self.schema = schema
    return self
```

Apply the same keyword-compatible signature to the existing failure fake so parser and transport regression tests continue to exercise production code:

```python
def with_structured_output(
    self, schema: type[object], *, method: str
) -> "FaultyStructuredChatModel":
    assert schema
    assert method
    return self
```

- [ ] **Step 2: Write failing tests for ordered fallback and successful-mode caching**

Add these focused tests using the existing `provider_hits()` and a valid `EvidenceJudgment` fixture:

```python
def direct_judgment() -> EvidenceJudgment:
    return EvidenceJudgment(
        decisions=[
            EvidenceDecision(
                chunk_id="paper-1-v1-chunk-0",
                support=SupportLabel.DIRECT,
            )
        ]
    )


def negotiating_provider(model: object) -> OpenAICompatibleLLMProvider:
    return OpenAICompatibleLLMProvider(
        model="test-model",
        api_key="test-key",
        base_url="https://example.test/v1",
        timeout=60.0,
        chat_model=model,
    )


def test_provider_caches_successful_json_schema_method() -> None:
    model = NegotiatingChatModel({"json_schema": direct_judgment()})
    provider = negotiating_provider(model)

    provider.judge("What dataset?", provider_hits())
    provider.judge("What dataset?", provider_hits())

    assert model.invocations == ["json_schema", "json_schema"]


def test_provider_falls_back_from_json_schema_to_function_calling_and_caches_it() -> None:
    model = NegotiatingChatModel(
        {
            "json_schema": FakeStatusError(400),
            "function_calling": direct_judgment(),
        }
    )
    provider = negotiating_provider(model)

    provider.judge("What dataset?", provider_hits())
    provider.judge("What dataset?", provider_hits())

    assert model.invocations == [
        "json_schema",
        "function_calling",
        "function_calling",
    ]
```

- [ ] **Step 3: Write failing tests proving bounded transport recovery does not trigger mode negotiation**

```python
@pytest.mark.parametrize("status_code", [401, 403, 429])
def test_provider_does_not_retry_auth_or_rate_limit_error(
    status_code: int,
) -> None:
    model = NegotiatingChatModel({"json_schema": FakeStatusError(status_code)})
    provider = negotiating_provider(model)

    with pytest.raises(FakeStatusError):
        provider.judge("What dataset?", provider_hits())

    assert model.invocations == ["json_schema"]


@pytest.mark.parametrize("status_code", [500, 503])
def test_provider_retries_transient_service_error_once_without_switching_mode(
    status_code: int,
) -> None:
    model = NegotiatingChatModel(
        {"json_schema": [FakeStatusError(status_code), valid_judgment()]}
    )
    provider = negotiating_provider(model)

    assert provider.judge("What dataset?", provider_hits()) == valid_judgment()

    assert model.invocations == ["json_schema", "json_schema"]
```

- [ ] **Step 4: Run the Task 1 tests and verify RED**

Run:

```powershell
cd E:\paperX\main\ai-service
conda run -n paperx-ai python -m pytest tests/test_llm_provider.py -q
```

Expected: FAIL because the Provider does not pass `method=...`, does not cache a method, and does not negotiate after a compatibility error.

- [ ] **Step 5: Implement the minimal ordered strategy and cache**

In `provider.py`, add only these constants/helpers and update the Provider instance:

```python
STRUCTURED_OUTPUT_METHODS = ("json_schema", "function_calling", "json_mode")


def _status_code(exc: Exception) -> int | None:
    direct = getattr(exc, "status_code", None)
    if isinstance(direct, int):
        return direct
    response = getattr(exc, "response", None)
    nested = getattr(response, "status_code", None)
    return nested if isinstance(nested, int) else None


def _can_try_next_mode(exc: Exception) -> bool:
    return isinstance(exc, (ValidationError, OutputParserException)) or _status_code(
        exc
    ) in {400, 422}
```

Initialize the cache after constructing/injecting the Chat Model:

```python
self._chat_model = chat_model
self._structured_output_method: str | None = None
```

Replace `_structured_output` with the ordered loop. Task 1 stops after the three native modes; Task 2 adds the final portable mode:

```python
def _structured_output(self, schema: type[Any], messages: object) -> Any:
    methods = list(STRUCTURED_OUTPUT_METHODS)
    if self._structured_output_method is not None:
        methods.remove(self._structured_output_method)
        methods.insert(0, self._structured_output_method)

    last_invalid: Exception | None = None
    for method in methods:
        try:
            result = self._chat_model.with_structured_output(
                schema, method=method
            ).invoke(messages)
            validated = schema.model_validate(result)
            self._structured_output_method = method
            return validated
        except Exception as exc:
            if not _can_try_next_mode(exc):
                raise
            if self._structured_output_method == method:
                self._structured_output_method = None
            last_invalid = exc

    raise InvalidAgentOutput("invalid structured model output") from last_invalid
```

Do not add broad logging or new exception classes in this task.

- [ ] **Step 6: Run Task 1 tests and verify GREEN**

Run:

```powershell
conda run -n paperx-ai python -m pytest tests/test_llm_provider.py -q
```

Expected: all provider tests PASS, including existing Pydantic/parser/timeout behavior.

- [ ] **Step 7: Commit Task 1**

```powershell
git add main/ai-service/app/agent/provider.py main/ai-service/tests/test_llm_provider.py
git commit -m "fix: negotiate structured llm output"
```

---

### Task 2: Portable prompt-JSON fallback

**Files:**
- Modify: `main/ai-service/tests/test_llm_provider.py`
- Modify: `main/ai-service/app/agent/provider.py`

**Interfaces:**
- Consumes: Task 1 ordered native methods and `_structured_output_method` cache.
- Produces: `PROMPT_JSON_METHOD = "prompt_json"`, `_schema_messages(schema, messages)`, `_parse_prompt_json(schema, result)`.
- Preserves: native structured methods remain first; plain Chat Completions is used only after all native modes fail compatibly.

- [ ] **Step 1: Extend the fake with a plain Chat Completions result**

Use LangChain's existing `AIMessage` test type and keep plain invocations separately observable:

```python
from langchain_core.messages import AIMessage


class NegotiatingChatModel:
    def __init__(self, results: dict[str, object], plain_result: object | None = None) -> None:
        self.results = results
        self.plain_result = plain_result
        self.requested_methods: list[str] = []
        self.invocations: list[str] = []
        self.messages_by_method: dict[str, object] = {}
        self.plain_messages: object | None = None

    def invoke(self, messages: object) -> object:
        self.invocations.append("prompt_json")
        self.plain_messages = messages
        if isinstance(self.plain_result, Exception):
            raise self.plain_result
        return self.plain_result
```

Update the structured runnable so the JSON-mode test can inspect the exact messages:

```python
def invoke(self, messages: object) -> object:
    assert messages
    self.owner.invocations.append(self.method)
    self.owner.messages_by_method[self.method] = messages
    result = self.owner.results[self.method]
    if isinstance(result, Exception):
        raise result
    return result
```

- [ ] **Step 2: Write failing tests for plain JSON and fenced JSON**

```python
VALID_JUDGMENT_JSON = (
    '{"decisions":[{"chunk_id":"paper-1-v1-chunk-0",'
    '"support":"DIRECT"}],"conflict_views":[]}'
)


@pytest.mark.parametrize(
    "content",
    [VALID_JUDGMENT_JSON, f"```json\n{VALID_JUDGMENT_JSON}\n```"],
)
def test_provider_falls_back_to_validated_prompt_json(content: str) -> None:
    model = NegotiatingChatModel(
        {
            "json_schema": FakeStatusError(400),
            "function_calling": FakeStatusError(400),
            "json_mode": FakeStatusError(422),
        },
        plain_result=AIMessage(content=content),
    )
    provider = negotiating_provider(model)

    result = provider.judge("What dataset?", provider_hits())

    assert result.decisions[0].support is SupportLabel.DIRECT
    assert model.invocations == [
        "json_schema",
        "function_calling",
        "json_mode",
        "prompt_json",
    ]
    assert "JSON Schema" in str(model.plain_messages)
```

- [ ] **Step 3: Write failing tests for JSON-mode schema instructions and invalid final output**

Update `FakeStructuredRunnable` to retain its messages in the owner, then add:

```python
def test_json_mode_receives_the_pydantic_json_schema() -> None:
    model = NegotiatingChatModel(
        {
            "json_schema": FakeStatusError(400),
            "function_calling": FakeStatusError(400),
            "json_mode": direct_judgment(),
        }
    )
    provider = negotiating_provider(model)

    provider.judge("What dataset?", provider_hits())

    assert "chunk_id" in str(model.messages_by_method["json_mode"])
    assert "conflict_views" in str(model.messages_by_method["json_mode"])


@pytest.mark.parametrize(
    "content",
    ["not json", "prefix {\"decisions\": []}", "{\"decisions\": []"],
)
def test_provider_rejects_invalid_prompt_json(content: str) -> None:
    model = NegotiatingChatModel(
        {
            "json_schema": FakeStatusError(400),
            "function_calling": FakeStatusError(400),
            "json_mode": FakeStatusError(400),
        },
        plain_result=AIMessage(content=content),
    )
    provider = negotiating_provider(model)

    with pytest.raises(InvalidAgentOutput, match="invalid structured model output"):
        provider.judge("What dataset?", provider_hits())
```

- [ ] **Step 4: Run Task 2 tests and verify RED**

Run:

```powershell
conda run -n paperx-ai python -m pytest tests/test_llm_provider.py -q
```

Expected: FAIL because native exhaustion currently raises `InvalidAgentOutput`, the plain Chat Model is never invoked, and `json_mode` does not receive the JSON Schema instruction.

- [ ] **Step 5: Implement Schema messages and strict full-result JSON parsing**

Add standard-library imports and helpers to `provider.py`:

```python
import json

from langchain_core.messages import AIMessage


PROMPT_JSON_METHOD = "prompt_json"


def _schema_messages(schema: type[Any], messages: object) -> list[object]:
    if not isinstance(messages, list):
        raise InvalidAgentOutput("structured messages must be a list")
    instruction = (
        "Return exactly one JSON object matching this JSON Schema. "
        "Do not use Markdown or add explanatory text.\n"
        + json.dumps(schema.model_json_schema(), ensure_ascii=False)
    )
    return [messages[0], ("system", instruction), *messages[1:]]


def _parse_prompt_json(schema: type[Any], result: object) -> Any:
    content = result.content if isinstance(result, AIMessage) else result
    if not isinstance(content, str):
        raise InvalidAgentOutput("invalid structured model output")
    text = content.strip()
    if text.startswith("```") and text.endswith("```"):
        lines = text.splitlines()
        if len(lines) >= 3 and lines[0].lower() in {"```", "```json"}:
            text = "\n".join(lines[1:-1]).strip()
    try:
        return schema.model_validate(json.loads(text))
    except (json.JSONDecodeError, ValidationError) as exc:
        raise InvalidAgentOutput("invalid structured model output") from exc
```

Do not scan for the first `{`/last `}` and do not repair malformed JSON.

- [ ] **Step 6: Add prompt JSON to the ordered loop**

Change the method list and invocation branch:

```python
methods = [*STRUCTURED_OUTPUT_METHODS, PROMPT_JSON_METHOD]
```

Inside the loop:

```python
method_messages = (
    _schema_messages(schema, messages)
    if method in {"json_mode", PROMPT_JSON_METHOD}
    else messages
)
if method == PROMPT_JSON_METHOD:
    validated = _parse_prompt_json(
        schema, self._chat_model.invoke(method_messages)
    )
else:
    result = self._chat_model.with_structured_output(
        schema, method=method
    ).invoke(method_messages)
    validated = schema.model_validate(result)
self._structured_output_method = method
return validated
```

When `PROMPT_JSON_METHOD` raises `InvalidAgentOutput`, re-raise it directly because there is no later mode. Native mode validation and parser failures continue to the next mode.

- [ ] **Step 7: Add cached-mode invalidation coverage**

Add a test that first caches `function_calling`, changes that fake result to a `400`, then confirms the same Provider reaches `json_mode` and caches it:

```python
def test_provider_renegotiates_when_cached_method_becomes_incompatible() -> None:
    model = NegotiatingChatModel(
        {
            "json_schema": FakeStatusError(400),
            "function_calling": direct_judgment(),
            "json_mode": direct_judgment(),
        }
    )
    provider = negotiating_provider(model)
    provider.judge("first", provider_hits())
    model.results["function_calling"] = FakeStatusError(400)

    provider.judge("second", provider_hits())
    provider.judge("third", provider_hits())

    assert model.invocations[-4:] == [
        "function_calling",
        "json_schema",
        "json_mode",
        "json_mode",
    ]
```

- [ ] **Step 8: Run Provider and Agent focused tests**

Run:

```powershell
conda run -n paperx-ai python -m pytest tests/test_llm_provider.py tests/test_agent_graph.py tests/test_agent_api.py -q
```

Expected: all selected tests PASS with no network calls.

- [ ] **Step 9: Commit Task 2**

```powershell
git add main/ai-service/app/agent/provider.py main/ai-service/tests/test_llm_provider.py
git commit -m "fix: fall back to portable llm json"
```

---

### Task 3: Documentation, regression and real compatible-model acceptance

**Files:**
- Modify: `SETUP.md`
- Modify: `AGENTS.md`

**Interfaces:**
- Consumes: Task 2 completed Provider negotiation.
- Produces: reproducible model compatibility documentation and truthful validation status.

- [ ] **Step 1: Update the setup contract**

In `SETUP.md`, replace wording that implies every OpenAI-compatible endpoint already supports the same structured protocol with this exact behavior summary:

```text
PaperX 只要求模型服务实现 OpenAI-compatible Chat Completions。AI 服务会依次尝试 json_schema、function_calling、json_mode 和普通 Prompt JSON，并在进程内缓存当前模型成功使用的方式。无需填写供应商类型或结构化模式。鉴权和限流不重试；连接错误、超时、408 和 5xx 会在 1.5 秒后使用同一模式重试一次，不会触发输出模式切换。模型至少需要可靠遵守 JSON 指令；受控恢复后仍不符合要求时返回 QA_RESPONSE_INVALID 或 QA_MODEL_FAILED。
```

Keep the existing `.env` instructions and do not add a new variable.

- [ ] **Step 2: Run full AI regression**

Run:

```powershell
cd E:\paperX\main\ai-service
conda run -n paperx-ai python -m pytest -q
```

Expected: all AI tests PASS; the current baseline is `233 passed, 1 skipped`, and the pass count must increase by the newly added Provider tests.

- [ ] **Step 3: Verify the local model configuration without printing the key**

After replacing the placeholder key in `main/.env`, run:

```powershell
conda run -n paperx-ai python -c "from app.core.settings import Settings; s=Settings(); assert s.llm_api_key and s.llm_api_key != 'replace-with-your-new-key'; print({'base_url': s.llm_base_url, 'model': s.llm_model, 'timeout': s.llm_timeout_seconds})"
```

Expected: exit code `0`; output contains only base URL, model and timeout, never the key.

- [ ] **Step 4: Start the AI service and run a real personal-KB question**

Start:

```powershell
conda activate paperx-ai
cd E:\paperX\main\ai-service
python -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

With the existing Backend, Milvus and Frontend running, open `/knowledge-bases/{kbId}/qa`, select a knowledge base that has indexed paragraphs, and ask a question directly supported by one uploaded paper.

Expected:

- UI status is answered rather than `QA_MODEL_FAILED`.
- The answer contains at least one citation whose paper and paragraph belong to that knowledge base.
- A second supported question succeeds; the unit cache test proves it starts from the cached mode.
- The AI terminal contains no API Key, full paper text or full answer.

- [ ] **Step 5: Verify failure classification**

Temporarily use an invalid key in the ignored local `main/.env`, restart Uvicorn, and submit one question.

Expected: `QA_MODEL_FAILED`. The Task 1 unit tests, rather than production logs, prove that this error class does not proceed through four output modes. Restore the valid key in `main/.env` after this check and restart Uvicorn.

- [ ] **Step 6: Update project progress truthfully**

Update the OpenAI-compatible capability row in `AGENTS.md` using exactly one status:

- `已完成`: full AI regression and real compatible-model acceptance both pass.
- `实现完成，真实兼容验收待完成`: automated regression passes but no valid real model/key is available or the real chain was not run.
- `实现中`: any automated test or real acceptance check exposes a code defect.

Record the actual test count, tested base provider/model without the key, acceptance result, design path, plan path and Task 1/2 commit IDs.

- [ ] **Step 7: Commit Task 3**

```powershell
git add SETUP.md AGENTS.md
git commit -m "docs: verify compatible model negotiation"
```

---

## Self-Review

### Spec Coverage

- Ordered generic negotiation and no provider branches: Tasks 1 and 2.
- Instance cache and cached-mode invalidation: Tasks 1 and 2.
- JSON-mode Schema instruction and strict Prompt JSON fallback: Task 2.
- No retry for authentication, rate limit, timeout, network or `5xx`: Task 1.
- Pydantic validation and existing downstream Agent contracts: Tasks 1 and 2.
- No new configuration, dependency, database, frontend or top-level module: Global Constraints and all file maps.
- Setup, full regression, real compatible-model acceptance and truthful progress: Task 3.

### Placeholder Scan

The plan contains no unresolved placeholders, unspecified error handling or cross-task shorthand. Real acceptance uses the existing `{kbId}` route parameter because the ID is runtime data selected from the user's own indexed knowledge base, not an unspecified implementation decision.

### Type Consistency

- Every mode name is one of `json_schema`、`function_calling`、`json_mode`、`prompt_json`.
- The Provider continues returning `EvidenceJudgment` or `AnswerDraft` through `schema.model_validate`.
- `_structured_output_method` is consistently `str | None` and is local to one Provider instance.
- Compatibility status extraction consistently supports both `exc.status_code` and `exc.response.status_code` without importing a provider SDK exception.

## 2026-07-22 实施与真实兼容验收记录

- 通用能力协商已经实现，顺序为 `json_schema -> function_calling -> json_mode -> prompt_json`，没有 DeepSeek 厂商特判。
- 完整 AI 回归结果为 `253 passed, 1 skipped`；真实 DeepSeek Provider smoke 的 `judge` 与 `answer` 均成功，并协商到 `json_mode`。
- 真实个人知识库问答已成功生成回答和段落级引用，证明 DeepSeek 可用于 PaperX，不再属于“模型不兼容”。
- 完整 QA 验收仍发现偶发 `QA_MODEL_FAILED`、相同检索命中的证据判断不一致和 `QA_RESPONSE_INVALID`。这些属于运行稳定性、错误可观测性和 Agent 输出可靠性缺陷，不应通过增加 DeepSeek 特判解决。
- 后续修复继续保持 OpenAI-compatible 通用边界，并以 `docs/superpowers/plans/2026-07-20-qa-agent-mvp.md` 的 2026-07-22 验收记录为入口。
