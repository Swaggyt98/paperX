"""CardWorker ? drives one structured-reading-card generation pass.

Inputs: a RabbitMQ message that carries the paper id and knowledge base
id. The worker fetches the parsed paragraphs from the Backend, asks the
LLM client for a nine-field card, and posts the result back. On any
recoverable failure it reports a FAILED status with a whitelisted error
code so the paper still appears in the UI as ``status = FAILED``.
"""

from __future__ import annotations

import logging
from typing import List, Protocol, Tuple

from app.card_generator.models import (
    CARD_INVALID_OUTPUT,
    CARD_MODEL_FAILED,
    CARD_SOURCE_NOT_FOUND,
    CardFields,
    CardGenerationMessage,
)
from app.card_generator.provider import LLMClient
from pydantic import ValidationError


logger = logging.getLogger(__name__)


class CardBackendClient(Protocol):
    """Narrow surface the worker needs from the Backend HTTP client."""

    def fetch_card_source(
        self, paper_id: int
    ) -> Tuple[int, List[Tuple[int, int, str]]] | None:
        """Return ``(knowledge_base_id, paragraphs)`` or ``None`` when missing."""

    def report_card(
        self,
        paper_id: int,
        status: str,
        fields: CardFields | None = None,
        error_code: str | None = None,
        error_message: str | None = None,
    ) -> None: ...


class CardWorker:
    def __init__(self, backend: CardBackendClient, llm: LLMClient) -> None:
        self._backend = backend
        self._llm = llm

    def handle(self, message: CardGenerationMessage) -> None:
        logger.info("card_generate_start paper_id=%s", message.paper_id)
        try:
            source = self._backend.fetch_card_source(message.paper_id)
        except Exception as exc:  # noqa: BLE001
            logger.exception("card_fetch_source_failed paper_id=%s", message.paper_id)
            self._fail(
                message.paper_id,
                CARD_MODEL_FAILED,
                f"Backend source fetch failed: {exc}",
            )
            return
        if source is None:
            self._fail(
                message.paper_id,
                CARD_SOURCE_NOT_FOUND,
                "Paper paragraphs were not found or paper is not PARSED.",
            )
            return
        _kb_id, paragraphs = source
        if not paragraphs:
            self._fail(
                message.paper_id,
                CARD_SOURCE_NOT_FOUND,
                "Paper paragraphs were empty.",
            )
            return
        try:
            fields = self._llm.extract_card(message.paper_id, paragraphs)
        except ValidationError as exc:
            logger.warning("card_invalid_output paper_id=%s err=%s", message.paper_id, exc)
            self._fail(
                message.paper_id,
                CARD_INVALID_OUTPUT,
                f"LLM output did not match CardSchema: {exc}",
            )
            return
        except Exception as exc:  # noqa: BLE001
            logger.exception("card_model_failed paper_id=%s", message.paper_id)
            self._fail(
                message.paper_id,
                CARD_MODEL_FAILED,
                f"LLM call failed: {exc}",
            )
            return
        if not fields.has_content():
            self._fail(
                message.paper_id,
                CARD_INVALID_OUTPUT,
                "LLM returned an empty card; refusing to persist.",
            )
            return
        try:
            self._backend.report_card(message.paper_id, "SUCCEEDED", fields=fields)
        except Exception as exc:  # noqa: BLE001
            logger.exception("card_callback_failed paper_id=%s", message.paper_id)
            self._fail(
                message.paper_id,
                CARD_MODEL_FAILED,
                f"Backend callback failed: {exc}",
            )
            return
        logger.info(
            "card_generate_done paper_id=%s research_problem_chars=%s",
            message.paper_id,
            len(fields.research_problem),
        )

    def _fail(self, paper_id: int, error_code: str, error_message: str) -> None:
        try:
            self._backend.report_card(
                paper_id, "FAILED", error_code=error_code, error_message=error_message
            )
        except Exception:  # noqa: BLE001
            logger.exception("card_fail_callback_failed paper_id=%s", paper_id)


__all__ = ["CardWorker", "CardBackendClient", "CardGenerationMessage"]
