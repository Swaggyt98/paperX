"""Models for the structured-reading-card generator.

The card generator runs a single LLM call per paper and parses the
output against a fixed nine-field schema that mirrors the
``paper_structured_cards`` table columns in the Backend
(see V17__paper_structured_cards.sql). The shape stays deliberately
small so the model can be told to leave any field blank rather than
hallucinate.
"""

from __future__ import annotations

from dataclasses import dataclass
from typing import List

from pydantic import BaseModel, Field, field_validator


class CardFields(BaseModel):
    """Nine-field payload produced by the LLM and persisted on the Backend.

    All string fields default to the empty string rather than None so
    the Backend's NOT NULL columns on the underlying MySQL table never
    fail. The LLM may explicitly emit ``null`` for fields it cannot
    fill; the ``_coerce_none_to_empty`` validator rewrites that into
    the same empty string the missing-field default would yield.
    """

    research_problem: str = Field(default="")
    method: str = Field(default="")
    experiment_setup: str = Field(default="")
    datasets: str = Field(default="")
    baselines: str = Field(default="")
    results: str = Field(default="")
    conclusions: str = Field(default="")
    limitations: str = Field(default="")
    recommended_questions: List[str] = Field(default_factory=list)

    @field_validator(
        "research_problem",
        "method",
        "experiment_setup",
        "datasets",
        "baselines",
        "results",
        "conclusions",
        "limitations",
        mode="before",
    )
    @classmethod
    def _coerce_none_to_empty(cls, value):
        return "" if value is None else value

    def has_content(self) -> bool:
        """Return True when at least one field carries real text."""
        text_fields = (
            self.research_problem,
            self.method,
            self.experiment_setup,
            self.datasets,
            self.baselines,
            self.results,
            self.conclusions,
            self.limitations,
        )
        return any(text.strip() for text in text_fields) or bool(self.recommended_questions)


class CardSchema(BaseModel):
    """Single top-level object the LLM must produce."""

    fields: CardFields


@dataclass(frozen=True)
class CardGenerationMessage:
    """RabbitMQ message body published by the Backend after a paper parses."""

    paper_id: int
    knowledge_base_id: int


# Error codes mirror the ``paper_structured_cards`` whitelist defined in
# PaperStructuredCardService.SUPPORTED_ERROR_CODES.
CARD_MODEL_FAILED = "CARD_MODEL_FAILED"
CARD_SOURCE_NOT_FOUND = "CARD_SOURCE_NOT_FOUND"
CARD_INVALID_OUTPUT = "CARD_INVALID_OUTPUT"
SUPPORTED_ERROR_CODES = frozenset({CARD_MODEL_FAILED, CARD_SOURCE_NOT_FOUND, CARD_INVALID_OUTPUT})
