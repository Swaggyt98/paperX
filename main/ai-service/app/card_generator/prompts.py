"""Prompt construction for the structured-reading-card generator.

We feed the LLM a single user message containing the ordered paragraphs
of the paper (already extracted by the parser worker and served by the
Backend at ``/api/v1/internal/papers/{paperId}/paragraphs``) and ask it
to populate a fixed nine-field JSON object. Each field is optional; the
model is told to leave the field blank rather than invent content.
"""

from __future__ import annotations

from typing import Iterable, List, Tuple

from app.card_generator.models import CardSchema


SYSTEM_PROMPT = (
    "You extract structured reading-card fields from a research paper for "
    "an academic search assistant. The user message below contains the "
    "ordered paragraphs of one paper; produce a single JSON object that "
    "matches the requested schema.\n\n"
    "Rules:\n"
    "1. Each field must reflect only what the paper actually states. If a "
    "section is missing or not discussed, leave the field as an empty "
    "string (or empty list for recommended_questions). Never invent "
    "datasets, baselines, or claims that the paper does not mention.\n"
    "2. Use the paper terminology and citations verbatim where useful; "
    "do not paraphrase equations or numeric results.\n"
    "3. Keep each field concise (one to three sentences). For "
    "recommended_questions, list up to three short questions a reader "
    "would naturally ask next, grounded in the paper content.\n"
    "4. Return exactly the JSON object ? no Markdown fences, no "
    "explanatory text, no trailing prose."
)


def card_extraction_messages(
    paper_id: int,
    paragraphs: Iterable[Tuple[int, int, str]],
) -> List[object]:
    """Build the (system, user) message pair for a card-extraction call.

    ``paragraphs`` is an iterable of ``(page_no, paragraph_index, text)``
    tuples, already in document order.
    """
    blocks: list[str] = []
    for page_no, paragraph_index, text in paragraphs:
        text = (text or "").strip()
        if not text:
            continue
        blocks.append(f"[page {page_no} | paragraph {paragraph_index}] {text}")
    if not blocks:
        user_body = (
            f"Paper id {paper_id} produced no readable paragraphs. "
            "Return a JSON object where every field is empty."
        )
    else:
        joined = "\n\n".join(blocks)
        user_body = (
            f"Paper id: {paper_id}\n"
            f"Paragraph count: {len(blocks)}\n\n"
            f"{joined}"
        )
    return [
        ("system", SYSTEM_PROMPT),
        ("user", user_body),
    ]


__all__ = ["SYSTEM_PROMPT", "card_extraction_messages", "CardSchema"]
