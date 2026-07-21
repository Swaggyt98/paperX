import json
from typing import Any, Protocol

from langchain_core.exceptions import OutputParserException
from langchain_core.messages import AIMessage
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
PROMPT_JSON_METHOD = "prompt_json"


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
        methods = [*STRUCTURED_OUTPUT_METHODS, PROMPT_JSON_METHOD]
        if self._structured_output_method is not None:
            methods.remove(self._structured_output_method)
            methods.insert(0, self._structured_output_method)

        last_invalid: Exception | None = None
        for method in methods:
            try:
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
            except Exception as exc:
                if method == PROMPT_JSON_METHOD and isinstance(
                    exc, InvalidAgentOutput
                ):
                    if self._structured_output_method != method:
                        raise
                    self._structured_output_method = None
                    last_invalid = exc
                    continue
                if not _can_try_next_mode(exc):
                    raise
                if self._structured_output_method == method:
                    self._structured_output_method = None
                last_invalid = exc

        raise InvalidAgentOutput("invalid structured model output") from last_invalid
