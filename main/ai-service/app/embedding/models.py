from dataclasses import dataclass


@dataclass(frozen=True)
class SourceParagraph:
    id: int
    page_no: int
    paragraph_index: int
    text: str


@dataclass(frozen=True)
class EmbeddingSource:
    paper_id: int
    knowledge_base_id: int
    embedding_status: str
    embedding_version: str | None
    paragraphs: tuple[SourceParagraph, ...]


@dataclass(frozen=True)
class EmbeddingTaskMessage:
    paper_id: int
    knowledge_base_id: int
    embedding_version: str


@dataclass(frozen=True)
class PaperChunk:
    chunk_id: str
    knowledge_base_id: int
    paper_id: int
    paragraph_id: int
    paragraph_ids: tuple[int, ...]
    page_no: int
    chunk_index: int
    text: str


@dataclass(frozen=True)
class SearchHit:
    chunk_id: str
    text: str
    score: float
    paper_id: int
    paragraph_id: int
    paragraph_ids: tuple[int, ...]
    page_no: int
