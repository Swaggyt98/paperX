"""Tests for the card_generator prompts."""

from __future__ import annotations

from app.card_generator.prompts import SYSTEM_PROMPT, card_extraction_messages


def test_system_prompt_forbids_hallucination() -> None:
    for needle in (
        "leave the field as an empty string",
        "Never invent",
        "Return exactly the JSON object",
    ):
        assert needle in SYSTEM_PROMPT


def test_messages_format_includes_paper_id_and_paragraphs() -> None:
    paragraphs = [
        (1, 0, "First paragraph about self-supervised learning."),
        (2, 1, "Second paragraph introducing BYOL."),
    ]
    messages = card_extraction_messages(4116, paragraphs)
    assert len(messages) == 2
    system_role, system_text = messages[0]
    user_role, user_text = messages[1]
    assert system_role == "system"
    assert user_role == "user"
    assert "Paper id: 4116" in user_text
    assert "[page 1 | paragraph 0]" in user_text
    assert "First paragraph" in user_text
    assert "[page 2 | paragraph 1]" in user_text


def test_messages_handle_empty_paragraphs() -> None:
    messages = card_extraction_messages(4116, [])
    _, user_text = messages[1]
    assert "no readable paragraphs" in user_text


def test_messages_skip_blank_paragraphs() -> None:
    paragraphs = [
        (1, 0, "   "),
        (2, 1, "Useful text"),
    ]
    messages = card_extraction_messages(4116, paragraphs)
    _, user_text = messages[1]
    assert "Useful text" in user_text
    assert "page 1" not in user_text
