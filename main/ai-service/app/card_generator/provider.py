"""Thin wrapper around the shared OpenAI-compatible LLM provider.

The agent already negotiated a working structured-output method
(json_schema / function_calling / json_mode / prompt_json) with the
LLM and exposed it as ``OpenAICompatibleLLMProvider.answer``. We reuse
that pipeline so the card generator benefits from the same retry,
fallback, and provider-caching behaviour, and keep the schema in one
place.
"""

from __future__ import annotations

from typing import Iterable, Protocol, Tuple

from app.agent.provider import OpenAICompatibleLLMProvider
from app.card_generator.models import CardFields, CardSchema, CardGenerationMessage
from app.card_generator.prompts import card_extraction_messages


class LLMClient(Protocol):
    """Narrow surface the CardWorker actually needs from the LLM layer."""

    def extract_card(
        self,
        paper_id: int,
        paragraphs: Iterable[Tuple[int, int, str]],
    ) -> CardFields: ...


class _LLMClientImpl:
    """Adapter that drives the existing OpenAI-compatible provider."""

    def __init__(self, provider: OpenAICompatibleLLMProvider) -> None:
        self._provider = provider

    def extract_card(
        self,
        paper_id: int,
        paragraphs: Iterable[Tuple[int, int, str]],
    ) -> CardFields:
        messages = card_extraction_messages(paper_id, paragraphs)
        draft: CardSchema = self._provider._with_transient_retry(  # noqa: SLF001
            lambda: self._provider._structured_output(  # noqa: SLF001
                CardSchema, messages
            )
        )
        return draft.fields


def build_default_llm_client(
    *,
    model: str,
    api_key: str,
    base_url: str,
    timeout: float,
) -> LLMClient:
    """Convenience factory that wires the shared OpenAI-compatible provider."""
    provider = OpenAICompatibleLLMProvider(
        model=model,
        api_key=api_key,
        base_url=base_url,
        timeout=timeout,
    )
    return _LLMClientImpl(provider)


__all__ = ["LLMClient", "build_default_llm_client", "CardGenerationMessage"]
