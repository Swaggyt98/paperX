from app.embedding.chunker import chunk_paragraphs
from app.embedding.models import SourceParagraph


class CharacterTokenCounter:
    def count_tokens(self, text: str) -> int:
        return len(text)


def paragraph(paragraph_id: int, page_no: int, index: int, text: str) -> SourceParagraph:
    return SourceParagraph(
        id=paragraph_id,
        page_no=page_no,
        paragraph_index=index,
        text=text,
    )


def test_short_paragraphs_merge_without_losing_source_ids() -> None:
    chunks = chunk_paragraphs(
        4001,
        3001,
        [
            paragraph(7001, 1, 0, "First short paragraph."),
            paragraph(7002, 1, 1, "Second short paragraph."),
        ],
        CharacterTokenCounter(),
        target_tokens=100,
        max_tokens=120,
        overlap_tokens=10,
    )

    assert len(chunks) == 1
    assert chunks[0].chunk_id == "paper-4001-v1-chunk-0"
    assert chunks[0].text == "First short paragraph. Second short paragraph."
    assert chunks[0].paragraph_id == 7001
    assert chunks[0].paragraph_ids == (7001, 7002)


def test_chunks_never_cross_page_boundaries() -> None:
    chunks = chunk_paragraphs(
        4001,
        3001,
        [
            paragraph(7001, 1, 0, "Page one."),
            paragraph(7002, 2, 0, "Page two."),
        ],
        CharacterTokenCounter(),
        target_tokens=100,
        max_tokens=120,
        overlap_tokens=10,
    )

    assert [chunk.page_no for chunk in chunks] == [1, 2]
    assert [chunk.paragraph_ids for chunk in chunks] == [(7001,), (7002,)]


def test_long_paragraph_splits_at_sentence_boundaries_under_hard_limit() -> None:
    chunks = chunk_paragraphs(
        4001,
        3001,
        [paragraph(7001, 1, 0, "A" * 30 + ". " + "B" * 30 + ". " + "C" * 30 + ".")],
        CharacterTokenCounter(),
        target_tokens=40,
        max_tokens=45,
        overlap_tokens=5,
    )

    assert len(chunks) == 3
    assert all(len(chunk.text) <= 45 for chunk in chunks)
    assert [chunk.paragraph_ids for chunk in chunks] == [(7001,), (7001,), (7001,)]


def test_single_long_sentence_uses_overlapping_windows() -> None:
    chunks = chunk_paragraphs(
        4001,
        3001,
        [paragraph(7001, 1, 0, "abcdefghijklmnopqrstuvwxyz")],
        CharacterTokenCounter(),
        target_tokens=8,
        max_tokens=10,
        overlap_tokens=3,
    )

    assert [chunk.text for chunk in chunks] == [
        "abcdefghij",
        "hijklmnopq",
        "opqrstuvwx",
        "vwxyz",
    ]
    assert [chunk.chunk_index for chunk in chunks] == [0, 1, 2, 3]
