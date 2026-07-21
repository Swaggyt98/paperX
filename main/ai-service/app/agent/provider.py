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
        self._structured_output_method: str | None = None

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
