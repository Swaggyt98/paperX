from concurrent.futures import ThreadPoolExecutor
from threading import Barrier, Event, Lock

import pytest
from langchain_core.exceptions import OutputParserException
from langchain_core.messages import AIMessage

from app.agent.models import (
    AnswerDraft,
    AnswerMode,
    EvidenceDecision,
    EvidenceJudgment,
    EvidenceLevel,
    InvalidAgentOutput,
    SupportLabel,
)
from app.agent.provider import OpenAICompatibleLLMProvider
from app.agent.prompts import (
    ANSWER_SYSTEM_PROMPT,
    INFERENCE_NOTICE,
    JUDGMENT_SYSTEM_PROMPT,
    answer_messages,
    judgment_messages,
)
from app.embedding.models import SearchHit


EVIDENCE_ONLY_CONCLUSION = "仅列出以下引用证据。"


class FakeStructuredChatModel:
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

    def invoke(self, messages: object) -> EvidenceJudgment | AnswerDraft:
        assert messages
        if self.schema is EvidenceJudgment:
            return EvidenceJudgment(
                decisions=[
                    EvidenceDecision(
                        chunk_id="paper-1-v1-chunk-0",
                        support=SupportLabel.DIRECT,
                    )
                ]
            )
        return AnswerDraft(
            conclusion="The paper uses Dataset A.",
            conclusion_citation_chunk_ids=["paper-1-v1-chunk-0"],
            sections=[],
            suggested_reading=[],
            unsupported_parts=[],
            uncertainty="No additional uncertainty identified.",
            contains_inference=False,
        )


def test_provider_uses_structured_schemas_without_network() -> None:
    fake = FakeStructuredChatModel()
    provider = OpenAICompatibleLLMProvider(
        model="test-model",
        api_key="test-key",
        base_url="https://example.test/v1",
        timeout=60.0,
        chat_model=fake,
    )
    hits = (
        SearchHit(
            "paper-1-v1-chunk-0",
            "Dataset A is used.",
            0.9,
            1,
            10,
            (10,),
            1,
        ),
    )

    judgment = provider.judge("What dataset?", hits)

    assert judgment.decisions[0].chunk_id == "paper-1-v1-chunk-0"
    assert fake.schemas == [EvidenceJudgment]

    draft = provider.answer(
        "What dataset?", AnswerMode.ACADEMIC, EvidenceLevel.LOW, hits
    )

    assert draft.conclusion == "The paper uses Dataset A."
    assert fake.schemas[-1] is AnswerDraft


def test_provider_disables_chat_openai_client_retries(monkeypatch: pytest.MonkeyPatch) -> None:
    for name in ("ALL_PROXY", "all_proxy"):
        monkeypatch.delenv(name, raising=False)

    provider = OpenAICompatibleLLMProvider(
        model="test-model",
        api_key="test-key",
        base_url="https://example.test/v1",
        timeout=60.0,
    )

    assert provider._chat_model.max_retries == 0
    assert provider._chat_model.root_client.max_retries == 0


def test_provider_uses_deterministic_temperature(monkeypatch: pytest.MonkeyPatch) -> None:
    for name in ("ALL_PROXY", "all_proxy"):
        monkeypatch.delenv(name, raising=False)

    provider = OpenAICompatibleLLMProvider(
        model="test-model",
        api_key="test-key",
        base_url="https://example.test/v1",
        timeout=60.0,
    )

    assert provider._chat_model.temperature == 0


def test_answer_prompt_forbids_ungrounded_output() -> None:
    assert INFERENCE_NOTICE in ANSWER_SYSTEM_PROMPT
    assert "unknown chunk IDs" in ANSWER_SYSTEM_PROMPT
    assert "library-external datasets" in ANSWER_SYSTEM_PROMPT
    assert "unsupported claims" in ANSWER_SYSTEM_PROMPT
    assert "uncertainty must be non-empty" in ANSWER_SYSTEM_PROMPT


def test_judgment_prompt_requests_structured_conflict_views() -> None:
    assert "conflict_views" in JUDGMENT_SYSTEM_PROMPT
    assert "empty list" in JUDGMENT_SYSTEM_PROMPT
    assert "two or more" in JUDGMENT_SYSTEM_PROMPT
    assert "conflicting or meaningfully different paper-level views" in JUDGMENT_SYSTEM_PROMPT
    assert "Do not mark conflict merely because the question says conflict" in JUDGMENT_SYSTEM_PROMPT


def test_judgment_prompt_requires_one_decision_per_dynamic_chunk_id() -> None:
    messages = judgment_messages("What dataset?", provider_hits())

    assert "exactly one decision for every supplied chunk ID" in messages[0][1]
    assert "Required decision count: 1" in messages[1][1]
    assert "paper-1-v1-chunk-0" in messages[1][1]


@pytest.mark.parametrize(
    ("mode", "required_instruction"),
    [
        (AnswerMode.CONCISE, "Keep the answer concise"),
        (AnswerMode.DETAILED, "Expand the evidence explanation and applicability boundaries"),
        (AnswerMode.ACADEMIC, "distinguish source conclusions from inference"),
        (AnswerMode.TABLE_COMPARE, "valid Markdown table"),
        (AnswerMode.REVIEW, "technical routes, strengths, weaknesses, conflicts, or trends"),
        (AnswerMode.EXPERIMENT_DESIGN, "Baseline, Dataset, and Ablation"),
        (AnswerMode.EVIDENCE_ONLY, "Only list cited evidence and source excerpts"),
    ],
)
def test_answer_prompt_applies_the_selected_mode_contract(
    mode: AnswerMode, required_instruction: str
) -> None:
    messages = answer_messages(
        "What does the paper report?",
        mode,
        EvidenceLevel.LOW,
        (
            SearchHit(
                "paper-1-v1-chunk-0",
                "Dataset A is used.",
                0.9,
                1,
                10,
                (10,),
                1,
            ),
        ),
    )

    assert required_instruction in messages[0][1]


def test_answer_prompt_requires_separate_conflicting_views_and_bidirectional_inference_flag() -> None:
    system_prompt = answer_messages(
        "Are the papers consistent?",
        AnswerMode.ACADEMIC,
        EvidenceLevel.HIGH,
        (),
    )[0][1]

    assert "one separately cited section per paper viewpoint" in system_prompt
    assert "paper/year or experimental setting" in system_prompt
    assert "do not force structured conflicting views into one conclusion" in system_prompt
    assert "contains_inference=true if and only if" in system_prompt


def test_answer_prompt_uses_structured_conflict_views_instead_of_question_keywords() -> None:
    messages = answer_messages(
        "Which papers study conflicting objectives?",
        AnswerMode.ACADEMIC,
        EvidenceLevel.HIGH,
        (
            SearchHit("first", "Paper A result.", 0.9, 4001, 10, (10,), 1),
            SearchHit("second", "Paper B result.", 0.8, 4002, 11, (11,), 1),
        ),
    )

    assert "Do not mark conflict merely because the question says conflict" in messages[0][1]
    assert "Structured conflict views: none" in messages[1][1]


def test_answer_prompt_explains_inference_flag_semantics_in_both_directions() -> None:
    system_prompt = answer_messages(
        "What can be inferred?", AnswerMode.ACADEMIC, EvidenceLevel.LOW, ()
    )[0][1]

    assert "Whenever any content is an inference, set contains_inference=true" in system_prompt
    assert "When no content is an inference, set contains_inference=false" in system_prompt
    assert "do not include the inference notice" in system_prompt


def test_answer_prompt_explains_exact_experiment_and_evidence_only_structures() -> None:
    experiment_prompt = answer_messages(
        "Design an experiment.", AnswerMode.EXPERIMENT_DESIGN, EvidenceLevel.LOW, ()
    )[0][1]
    evidence_prompt = answer_messages(
        "Show evidence.", AnswerMode.EVIDENCE_ONLY, EvidenceLevel.LOW, ()
    )[0][1]

    assert "three separate sections" in experiment_prompt
    assert "exactly one" in evidence_prompt
    assert "suggested_reading=[] and unsupported_parts=[]" in evidence_prompt
    assert EVIDENCE_ONLY_CONCLUSION in evidence_prompt
    assert "For structured conflict views" in evidence_prompt
    assert "one evidence section per paper" in evidence_prompt


class FaultyStructuredChatModel:
    def __init__(self, result: object) -> None:
        self.result = result

    def with_structured_output(
        self, schema: type[object], *, method: str
    ) -> "FaultyStructuredChatModel":
        assert schema
        assert method
        return self

    def invoke(self, messages: object) -> object:
        if isinstance(self.result, Exception):
            raise self.result
        return self.result


def faulty_provider(result: object) -> OpenAICompatibleLLMProvider:
    return OpenAICompatibleLLMProvider(
        model="test-model",
        api_key="test-key",
        base_url="https://example.test/v1",
        timeout=60.0,
        chat_model=FaultyStructuredChatModel(result),
    )


def provider_hits() -> tuple[SearchHit, ...]:
    return (
        SearchHit("paper-1-v1-chunk-0", "Dataset A.", 0.9, 1, 10, (10,), 1),
    )


@pytest.mark.parametrize("operation", ["judge", "answer"])
def test_provider_converts_pydantic_structured_output_failure(
    operation: str,
) -> None:
    provider = faulty_provider({})

    with pytest.raises(InvalidAgentOutput, match="invalid structured model output"):
        if operation == "judge":
            provider.judge("What dataset?", provider_hits())
        else:
            provider.answer(
                "What dataset?", AnswerMode.CONCISE, EvidenceLevel.LOW, provider_hits()
            )


def test_provider_converts_langchain_output_parser_failure() -> None:
    provider = faulty_provider(OutputParserException("invalid structured JSON"))

    with pytest.raises(InvalidAgentOutput, match="invalid structured model output"):
        provider.answer(
            "What dataset?", AnswerMode.CONCISE, EvidenceLevel.LOW, provider_hits()
        )


def test_provider_does_not_convert_transport_failure() -> None:
    provider = faulty_provider(TimeoutError("model timed out"))

    with pytest.raises(TimeoutError, match="model timed out"):
        provider.answer(
            "What dataset?", AnswerMode.CONCISE, EvidenceLevel.LOW, provider_hits()
        )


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
        self.owner.before_invoke(self.method)
        self.owner.invocations.append(self.method)
        self.owner.messages_by_method[self.method] = messages
        result = self.owner.results[self.method]
        if isinstance(result, list):
            result = result.pop(0)
        if isinstance(result, Exception):
            raise result
        return result


class NegotiatingChatModel:
    def __init__(
        self, results: dict[str, object], plain_result: object | None = None
    ) -> None:
        self.results = results
        self.plain_result = plain_result
        self.invocations: list[str] = []
        self.messages_by_method: dict[str, object] = {}
        self.plain_messages: object | None = None

    def before_invoke(self, method: str) -> None:
        pass

    def invoke(self, messages: object) -> object:
        self.invocations.append("prompt_json")
        self.plain_messages = messages
        if isinstance(self.plain_result, Exception):
            raise self.plain_result
        return self.plain_result

    def with_structured_output(
        self, schema: type[object], *, method: str
    ) -> FakeStructuredRunnable:
        assert schema
        return FakeStructuredRunnable(self, method)


def direct_judgment() -> EvidenceJudgment:
    return EvidenceJudgment(
        decisions=[
            EvidenceDecision(
                chunk_id="paper-1-v1-chunk-0",
                support=SupportLabel.DIRECT,
            )
        ]
    )


VALID_JUDGMENT_JSON = (
    '{"decisions":[{"chunk_id":"paper-1-v1-chunk-0",'
    '"support":"DIRECT"}],"conflict_views":[]}'
)


def negotiating_provider(model: object) -> OpenAICompatibleLLMProvider:
    return OpenAICompatibleLLMProvider(
        model="test-model",
        api_key="test-key",
        base_url="https://example.test/v1",
        timeout=60.0,
        chat_model=model,
    )


class ObservedLock:
    def __init__(self) -> None:
        self._lock = Lock()
        self._guard = Lock()
        self._attempts = 0
        self.second_attempted = Event()

    def __enter__(self) -> "ObservedLock":
        with self._guard:
            self._attempts += 1
            if self._attempts == 2:
                self.second_attempted.set()
        self._lock.acquire()
        return self

    def __exit__(self, *args: object) -> None:
        self._lock.release()


class BlockingColdNegotiationModel(NegotiatingChatModel):
    def __init__(self) -> None:
        super().__init__(
            {
                "json_schema": FakeStatusError(400),
                "function_calling": direct_judgment(),
            }
        )
        self.first_invocation_started = Event()
        self.release_first_invocation = Event()
        self._json_schema_calls = 0
        self._calls_lock = Lock()

    def before_invoke(self, method: str) -> None:
        if method != "json_schema":
            return
        with self._calls_lock:
            self._json_schema_calls += 1
            first = self._json_schema_calls == 1
        if first:
            self.first_invocation_started.set()
            assert self.release_first_invocation.wait(timeout=5)


class ConcurrentWarmCacheModel(NegotiatingChatModel):
    def __init__(self) -> None:
        super().__init__({"json_schema": direct_judgment()})
        self.warm_barrier: Barrier | None = None

    def before_invoke(self, method: str) -> None:
        if method == "json_schema" and self.warm_barrier is not None:
            self.warm_barrier.wait(timeout=5)


def test_provider_negotiates_once_for_concurrent_cold_callers() -> None:
    model = BlockingColdNegotiationModel()
    provider = negotiating_provider(model)
    observed_lock = ObservedLock()
    provider._negotiation_lock = observed_lock

    with ThreadPoolExecutor(max_workers=2) as executor:
        first = executor.submit(provider.judge, "first", provider_hits())
        assert model.first_invocation_started.wait(timeout=5)
        second = executor.submit(provider.judge, "second", provider_hits())
        second_waited = observed_lock.second_attempted.wait(timeout=5)
        model.release_first_invocation.set()

        assert second_waited
        assert first.result(timeout=5).decisions[0].support is SupportLabel.DIRECT
        assert second.result(timeout=5).decisions[0].support is SupportLabel.DIRECT

    assert model.invocations == [
        "json_schema",
        "function_calling",
        "function_calling",
    ]


def test_provider_does_not_serialize_concurrent_warm_cache_calls() -> None:
    model = ConcurrentWarmCacheModel()
    provider = negotiating_provider(model)
    provider.judge("prime", provider_hits())
    model.warm_barrier = Barrier(2)

    with ThreadPoolExecutor(max_workers=2) as executor:
        results = [
            executor.submit(provider.judge, question, provider_hits())
            for question in ("first", "second")
        ]

        assert all(
            result.result(timeout=5).decisions[0].support is SupportLabel.DIRECT
            for result in results
        )

    assert model.invocations == ["json_schema", "json_schema", "json_schema"]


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


@pytest.mark.parametrize("status_code", [401, 403, 429])
def test_provider_does_not_retry_non_transient_http_error(
    status_code: int,
) -> None:
    model = NegotiatingChatModel({"json_schema": FakeStatusError(status_code)})
    provider = negotiating_provider(model)

    with pytest.raises(FakeStatusError):
        provider.judge("What dataset?", provider_hits())

    assert model.invocations == ["json_schema"]


@pytest.mark.parametrize("status_code", [500, 503])
def test_provider_retries_server_error_once(
    status_code: int, monkeypatch: pytest.MonkeyPatch, caplog: pytest.LogCaptureFixture
) -> None:
    model = NegotiatingChatModel(
        {"json_schema": [FakeStatusError(status_code), direct_judgment()]}
    )
    provider = negotiating_provider(model)
    delays: list[float] = []
    monkeypatch.setattr("app.agent.provider.sleep", delays.append)

    result = provider.judge("What dataset?", provider_hits())

    assert result.decisions[0].support is SupportLabel.DIRECT
    assert model.invocations == ["json_schema", "json_schema"]
    assert delays == [1.5]
    assert "qa_model_retry error_type=FakeStatusError status=" in caplog.text
    assert "What dataset?" not in caplog.text


def test_provider_retries_timeout_once_then_propagates(monkeypatch: pytest.MonkeyPatch) -> None:
    model = NegotiatingChatModel({"json_schema": TimeoutError("timed out")})
    provider = negotiating_provider(model)
    delays: list[float] = []
    monkeypatch.setattr("app.agent.provider.sleep", delays.append)

    with pytest.raises(TimeoutError, match="timed out"):
        provider.judge("What dataset?", provider_hits())

    assert model.invocations == ["json_schema", "json_schema"]
    assert delays == [1.5]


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
    "content", ["not json", 'prefix {"decisions": []}', '{"decisions": []']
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


def test_provider_rejects_fenced_json_with_trailing_explanation() -> None:
    model = NegotiatingChatModel(
        {
            "json_schema": FakeStatusError(400),
            "function_calling": FakeStatusError(400),
            "json_mode": FakeStatusError(400),
        },
        plain_result=AIMessage(
            content=f"```json\n{VALID_JUDGMENT_JSON}\ntrailing explanation ```"
        ),
    )
    provider = negotiating_provider(model)

    with pytest.raises(InvalidAgentOutput, match="invalid structured model output"):
        provider.judge("What dataset?", provider_hits())


def test_provider_renegotiates_when_cached_prompt_json_becomes_invalid() -> None:
    model = NegotiatingChatModel(
        {
            "json_schema": FakeStatusError(400),
            "function_calling": FakeStatusError(400),
            "json_mode": FakeStatusError(400),
        },
        plain_result=AIMessage(content=VALID_JUDGMENT_JSON),
    )
    provider = negotiating_provider(model)
    provider.judge("first", provider_hits())
    model.plain_result = AIMessage(content="not json")
    model.results["json_schema"] = direct_judgment()

    provider.judge("second", provider_hits())
    provider.judge("third", provider_hits())

    assert model.invocations == [
        "json_schema",
        "function_calling",
        "json_mode",
        "prompt_json",
        "prompt_json",
        "json_schema",
        "json_schema",
    ]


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
