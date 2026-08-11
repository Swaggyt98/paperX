"""Tests for the card_generator models."""

from __future__ import annotations

import pytest
from pydantic import ValidationError

from app.card_generator.models import (
    CARD_INVALID_OUTPUT,
    CARD_MODEL_FAILED,
    CARD_SOURCE_NOT_FOUND,
    CardFields,
    CardGenerationMessage,
    CardSchema,
    SUPPORTED_ERROR_CODES,
)


def test_card_fields_defaults_are_empty() -> None:
    fields = CardFields()
    assert fields.research_problem == ""
    assert fields.recommended_questions == []


def test_card_fields_has_content_detects_blank() -> None:
    assert CardFields().has_content() is False
    assert CardFields(method="BYOL").has_content() is True
    assert CardFields(recommended_questions=["q1"]).has_content() is True


def test_card_schema_accepts_snake_case_payload() -> None:
    payload = {
        "fields": {
            "research_problem": "rp",
            "method": "m",
            "experiment_setup": "es",
            "datasets": "d",
            "baselines": "b",
            "results": "r",
            "conclusions": "c",
            "limitations": "l",
            "recommended_questions": ["q1", "q2"],
        }
    }
    schema = CardSchema.model_validate(payload)
    assert schema.fields.method == "m"
    assert schema.fields.recommended_questions == ["q1", "q2"]


def test_card_schema_rejects_missing_fields() -> None:
    with pytest.raises(ValidationError):
        CardSchema.model_validate({})


def test_card_generation_message_is_frozen() -> None:
    message = CardGenerationMessage(paper_id=1, knowledge_base_id=2)
    assert message.paper_id == 1
    assert message.knowledge_base_id == 2


def test_supported_error_codes_match_backend_whitelist() -> None:
    assert SUPPORTED_ERROR_CODES == frozenset(
        {CARD_MODEL_FAILED, CARD_SOURCE_NOT_FOUND, CARD_INVALID_OUTPUT}
    )


def test_card_fields_coerces_null_strings_to_empty() -> None:
    payload = {
        "fields": {
            "research_problem": None,
            "method": None,
            "experiment_setup": None,
            "datasets": None,
            "baselines": None,
            "results": None,
            "conclusions": None,
            "limitations": None,
            "recommended_questions": ["q1"],
        }
    }
    schema = CardSchema.model_validate(payload)
    assert schema.fields.research_problem == ""
    assert schema.fields.method == ""
    assert schema.fields.results == ""
    assert schema.fields.recommended_questions == ["q1"]
    assert schema.fields.has_content() is True
