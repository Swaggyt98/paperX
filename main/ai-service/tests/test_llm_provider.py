from app.agent.models import (
    AnswerDraft,
    AnswerMode,
    EvidenceDecision,
    EvidenceJudgment,
    EvidenceLevel,
    SupportLabel,
)
from app.agent.provider import OpenAICompatibleLLMProvider
from app.agent.prompts import ANSWER_SYSTEM_PROMPT, INFERENCE_NOTICE
from app.embedding.models import SearchHit


class FakeStructuredChatModel:
    def __init__(self) -> None:
        self.schemas: list[type[object]] = []
        self.schema: type[object] | None = None

    def with_structured_output(self, schema: type[object]) -> "FakeStructuredChatModel":
        self.schemas.append(schema)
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
            uncertainty="",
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


def test_answer_prompt_forbids_ungrounded_output() -> None:
    assert INFERENCE_NOTICE in ANSWER_SYSTEM_PROMPT
    assert "unknown chunk IDs" in ANSWER_SYSTEM_PROMPT
    assert "library-external datasets" in ANSWER_SYSTEM_PROMPT
    assert "unsupported claims" in ANSWER_SYSTEM_PROMPT
