"""Tests for the card_generator CardWorker.

Uses a fake backend and fake LLM so no real network or DeepSeek
traffic is required.
"""

from __future__ import annotations

import pytest

from app.card_generator.models import (
    CARD_INVALID_OUTPUT,
    CARD_MODEL_FAILED,
    CARD_SOURCE_NOT_FOUND,
    SUPPORTED_ERROR_CODES,
    CardFields,
    CardGenerationMessage,
)
from app.card_generator.provider import LLMClient
from app.card_generator.worker import CardWorker


class FakeBackend:
    def __init__(self) -> None:
        self.source = None  # type: tuple[int, list[tuple[int, int, str]]] | None
        self.calls: list[dict] = []

    def fetch_card_source(self, paper_id):  # noqa: ARG002
        return self.source

    def report_card(
        self,
        paper_id,
        status,
        fields=None,
        error_code=None,
        error_message=None,
    ):
        self.calls.append(
            {
                "paper_id": paper_id,
                "status": status,
                "fields": fields,
                "error_code": error_code,
                "error_message": error_message,
            }
        )


class FakeLLM:
    def __init__(self, fields: CardFields | None, raises: Exception | None = None) -> None:
        self._fields = fields
        self._raises = raises

    def extract_card(self, paper_id, paragraphs):  # noqa: ARG002
        if self._raises is not None:
            raise self._raises
        assert self._fields is not None
        return self._fields


def _message(paper_id: int = 4116) -> CardGenerationMessage:
    return CardGenerationMessage(paper_id=paper_id, knowledge_base_id=3026)


def test_worker_persists_succeeded_card() -> None:
    backend = FakeBackend()
    backend.source = (3026, [(1, 0, "Paragraph one."), (2, 0, "Paragraph two.")])
    llm = FakeLLM(CardFields(method="BYOL", results="positive results"))
    worker = CardWorker(backend=backend, llm=llm)  # type: ignore[arg-type]
    worker.handle(_message())
    assert len(backend.calls) == 1
    call = backend.calls[0]
    assert call["status"] == "SUCCEEDED"
    assert call["error_code"] is None
    assert call["fields"].method == "BYOL"


def test_worker_marks_source_not_found_when_backend_returns_none() -> None:
    backend = FakeBackend()
    backend.source = None
    llm = FakeLLM(CardFields(method="ignored"))
    worker = CardWorker(backend=backend, llm=llm)  # type: ignore[arg-type]
    worker.handle(_message())
    assert backend.calls[0]["status"] == "FAILED"
    assert backend.calls[0]["error_code"] == CARD_SOURCE_NOT_FOUND


def test_worker_marks_source_not_found_when_paragraphs_empty() -> None:
    backend = FakeBackend()
    backend.source = (3026, [])
    worker = CardWorker(backend=backend, llm=FakeLLM(CardFields(method="x")))  # type: ignore[arg-type]
    worker.handle(_message())
    assert backend.calls[0]["error_code"] == CARD_SOURCE_NOT_FOUND


def test_worker_marks_invalid_output_when_llm_returns_empty_card() -> None:
    backend = FakeBackend()
    backend.source = (3026, [(1, 0, "anything")])
    llm = FakeLLM(CardFields())  # empty
    worker = CardWorker(backend=backend, llm=llm)  # type: ignore[arg-type]
    worker.handle(_message())
    assert backend.calls[0]["status"] == "FAILED"
    assert backend.calls[0]["error_code"] == CARD_INVALID_OUTPUT


def test_worker_marks_model_failed_on_llm_exception() -> None:
    backend = FakeBackend()
    backend.source = (3026, [(1, 0, "anything")])
    llm = FakeLLM(None, raises=RuntimeError("upstream boom"))
    worker = CardWorker(backend=backend, llm=llm)  # type: ignore[arg-type]
    worker.handle(_message())
    assert backend.calls[0]["status"] == "FAILED"
    assert backend.calls[0]["error_code"] == CARD_MODEL_FAILED
    assert "upstream boom" in backend.calls[0]["error_message"]


def test_supported_error_codes_stable() -> None:
    assert SUPPORTED_ERROR_CODES == frozenset(
        {CARD_MODEL_FAILED, CARD_SOURCE_NOT_FOUND, CARD_INVALID_OUTPUT}
    )
