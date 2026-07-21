from typing import Any, Protocol

from langchain_core.exceptions import OutputParserException
from pydantic import ValidationError

from app.agent.models import (
    AnswerDraft,
    AnswerMode,
    ConflictView,
    EvidenceJudgment,
    EvidenceLevel,
    InvalidAgentOutput,
)
from app.agent.prompts import answer_messages, judgment_messages
from app.embedding.models import SearchHit


class LLMProvider(Protocol):
    def judge(self, question: str, hits: tuple[SearchHit, ...]) -> EvidenceJudgment: ...

    def answer(
        self,
        question: str,
        mode: AnswerMode,
        evidence_level: EvidenceLevel,
        hits: tuple[SearchHit, ...],
        conflict_views: tuple[ConflictView, ...] = (),
    ) -> AnswerDraft: ...


class OpenAICompatibleLLMProvider:
    def __init__(
        self,
        model: str,
        api_key: str,
        base_url: str,
        timeout: float,
        chat_model: Any | None = None,
    ) -> None:
        if chat_model is None:
            from langchain_openai import ChatOpenAI

            chat_model = ChatOpenAI(
                model=model,
                api_key=api_key,
                base_url=base_url,
                timeout=timeout,
            )
        self._chat_model = chat_model

    def judge(self, question: str, hits: tuple[SearchHit, ...]) -> EvidenceJudgment:
        return self._structured_output(
            EvidenceJudgment, judgment_messages(question, hits)
        )

    def answer(
        self,
        question: str,
        mode: AnswerMode,
        evidence_level: EvidenceLevel,
        hits: tuple[SearchHit, ...],
        conflict_views: tuple[ConflictView, ...] = (),
    ) -> AnswerDraft:
        return self._structured_output(
            AnswerDraft,
            answer_messages(question, mode, evidence_level, hits, conflict_views),
        )

    def _structured_output(self, schema: type[Any], messages: object) -> Any:
        try:
            result = self._chat_model.with_structured_output(schema).invoke(messages)
            return schema.model_validate(result)
        except (ValidationError, OutputParserException) as exc:
            raise InvalidAgentOutput("invalid structured model output") from exc
