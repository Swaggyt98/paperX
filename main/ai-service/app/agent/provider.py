import json
import logging
from threading import Lock
from time import sleep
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
TRANSIENT_RETRY_DELAY_SECONDS = 1.5
logger = logging.getLogger(__name__)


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


def _is_transient_failure(exc: Exception) -> bool:
    status = _status_code(exc)
    if status is not None:
        return status == 408 or status >= 500
    current: BaseException | None = exc
    while current is not None:
        if isinstance(current, (TimeoutError, ConnectionError, OSError)) or type(
            current
        ).__name__ in {
            "APIConnectionError",
            "APITimeoutError",
            "ConnectError",
            "ConnectTimeout",
            "PoolTimeout",
            "ReadTimeout",
            "RemoteProtocolError",
            "WriteTimeout",
        }:
            return True
        current = current.__cause__ or current.__context__
    return False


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
    if text.startswith("```"):
        lines = text.splitlines()
        if (
            len(lines) >= 3
            and lines[0].lower() in {"```", "```json"}
            and lines[-1] == "```"
        ):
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
                temperature=0,
                max_retries=0,
            )
        self._chat_model = chat_model
        self._structured_output_method: str | None = None
        self._negotiation_lock = Lock()

    def judge(self, question: str, hits: tuple[SearchHit, ...]) -> EvidenceJudgment:
        return self._with_transient_retry(
            lambda: self._structured_output(
                EvidenceJudgment, judgment_messages(question, hits)
            )
        )

    def answer(
        self,
        question: str,
        mode: AnswerMode,
        evidence_level: EvidenceLevel,
        hits: tuple[SearchHit, ...],
        conflict_views: tuple[ConflictView, ...] = (),
    ) -> AnswerDraft:
        return self._with_transient_retry(
            lambda: self._structured_output(
                AnswerDraft,
                answer_messages(question, mode, evidence_level, hits, conflict_views),
            )
        )

    def _with_transient_retry(self, operation: Any) -> Any:
        try:
            return operation()
        except Exception as exc:
            if not _is_transient_failure(exc):
                raise
            logger.warning(
                "qa_model_retry error_type=%s status=%s delay_seconds=%s",
                type(exc).__name__,
                _status_code(exc),
                TRANSIENT_RETRY_DELAY_SECONDS,
            )
            sleep(TRANSIENT_RETRY_DELAY_SECONDS)
            return operation()

    def _structured_output(self, schema: type[Any], messages: object) -> Any:
        failed_method: str | None = None
        all_methods = [*STRUCTURED_OUTPUT_METHODS, PROMPT_JSON_METHOD]

        while True:
            cached_method = self._structured_output_method
            if cached_method is not None:
                try:
                    return self._invoke_method(cached_method, schema, messages)
                except Exception as exc:
                    if not (
                        _can_try_next_mode(exc)
                        or cached_method == PROMPT_JSON_METHOD
                        and isinstance(exc, InvalidAgentOutput)
                    ):
                        raise
                    failed_method = cached_method

            with self._negotiation_lock:
                current_method = self._structured_output_method
                if failed_method is not None:
                    if current_method != failed_method:
                        failed_method = None
                        continue
                    self._structured_output_method = None
                    methods = [
                        method for method in all_methods if method != failed_method
                    ]
                elif current_method is not None:
                    continue
                else:
                    methods = all_methods

                validated, method = self._negotiate(schema, messages, methods)
                self._structured_output_method = method
                return validated

    def _invoke_method(
        self, method: str, schema: type[Any], messages: object
    ) -> Any:
        method_messages = (
            _schema_messages(schema, messages)
            if method in {"json_mode", PROMPT_JSON_METHOD}
            else messages
        )
        if method == PROMPT_JSON_METHOD:
            return _parse_prompt_json(schema, self._chat_model.invoke(method_messages))
        result = self._chat_model.with_structured_output(
            schema, method=method
        ).invoke(method_messages)
        return schema.model_validate(result)

    def _negotiate(
        self, schema: type[Any], messages: object, methods: list[str]
    ) -> tuple[Any, str]:
        last_invalid: Exception | None = None
        for method in methods:
            try:
                return self._invoke_method(method, schema, messages), method
            except Exception as exc:
                if method == PROMPT_JSON_METHOD and isinstance(exc, InvalidAgentOutput):
                    raise
                if not _can_try_next_mode(exc):
                    raise
                last_invalid = exc

        raise InvalidAgentOutput("invalid structured model output") from last_invalid
