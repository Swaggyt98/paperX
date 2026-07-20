from dataclasses import dataclass
import re
from typing import Protocol

from app.embedding.models import PaperChunk, SourceParagraph


class TokenCounter(Protocol):
    def count_tokens(self, text: str) -> int:
        """Return a deterministic token count."""


@dataclass(frozen=True)
class _Segment:
    page_no: int
    text: str
    paragraph_ids: tuple[int, ...]


def chunk_paragraphs(
    paper_id: int,
    knowledge_base_id: int,
    paragraphs: list[SourceParagraph] | tuple[SourceParagraph, ...],
    token_counter: TokenCounter,
    target_tokens: int = 384,
    max_tokens: int = 480,
    overlap_tokens: int = 40,
) -> list[PaperChunk]:
    segments: list[_Segment] = []
    for paragraph in paragraphs:
        text = " ".join(paragraph.text.split())
        if not text:
            continue
        for part in _split_long_text(text, token_counter, max_tokens, overlap_tokens):
            segments.append(_Segment(paragraph.page_no, part, (paragraph.id,)))

    merged: list[_Segment] = []
    current: _Segment | None = None
    for segment in segments:
        if current is None:
            current = segment
            continue
        combined = f"{current.text} {segment.text}"
        can_merge = (
            current.page_no == segment.page_no
            and token_counter.count_tokens(current.text) < target_tokens
            and token_counter.count_tokens(combined) <= max_tokens
        )
        if can_merge:
            current = _Segment(
                current.page_no,
                combined,
                _ordered_unique(current.paragraph_ids + segment.paragraph_ids),
            )
        else:
            merged.append(current)
            current = segment
    if current is not None:
        merged.append(current)

    return [
        PaperChunk(
            chunk_id=f"paper-{paper_id}-v1-chunk-{index}",
            knowledge_base_id=knowledge_base_id,
            paper_id=paper_id,
            paragraph_id=segment.paragraph_ids[0],
            paragraph_ids=segment.paragraph_ids,
            page_no=segment.page_no,
            chunk_index=index,
            text=segment.text,
        )
        for index, segment in enumerate(merged)
    ]


def _split_long_text(
    text: str,
    token_counter: TokenCounter,
    max_tokens: int,
    overlap_tokens: int,
) -> list[str]:
    if token_counter.count_tokens(text) <= max_tokens:
        return [text]

    parts: list[str] = []
    for sentence in filter(None, re.split(r"(?<=[。！？!?\.])\s*", text)):
        if token_counter.count_tokens(sentence) <= max_tokens:
            parts.append(sentence)
        else:
            parts.extend(_window_text(sentence, token_counter, max_tokens, overlap_tokens))

    combined: list[str] = []
    current = ""
    for part in parts:
        candidate = part if not current else f"{current} {part}"
        if current and token_counter.count_tokens(candidate) > max_tokens:
            combined.append(current)
            current = part
        else:
            current = candidate
    if current:
        combined.append(current)
    return combined


def _window_text(
    text: str,
    token_counter: TokenCounter,
    max_tokens: int,
    overlap_tokens: int,
) -> list[str]:
    windows: list[str] = []
    start = 0
    while start < len(text):
        end = _largest_end(text, start, token_counter, max_tokens)
        windows.append(text[start:end])
        if end == len(text):
            break
        next_start = _overlap_start(text, start, end, token_counter, overlap_tokens)
        start = max(start + 1, next_start)
    return windows


def _largest_end(text: str, start: int, token_counter: TokenCounter, limit: int) -> int:
    low, high = start + 1, len(text)
    best = low
    while low <= high:
        middle = (low + high) // 2
        if token_counter.count_tokens(text[start:middle]) <= limit:
            best = middle
            low = middle + 1
        else:
            high = middle - 1
    return best


def _overlap_start(
    text: str,
    start: int,
    end: int,
    token_counter: TokenCounter,
    overlap_tokens: int,
) -> int:
    low, high = start, end
    best = end
    while low <= high:
        middle = (low + high) // 2
        if token_counter.count_tokens(text[middle:end]) <= overlap_tokens:
            best = middle
            high = middle - 1
        else:
            low = middle + 1
    return best


def _ordered_unique(values: tuple[int, ...]) -> tuple[int, ...]:
    return tuple(dict.fromkeys(values))
