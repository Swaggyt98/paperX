import pytest

from app.embedding.models import EmbeddingSource, EmbeddingTaskMessage, SourceParagraph
from app.embedding.worker import EmbeddingWorker


class RecordingBackend:
    def __init__(self, source: EmbeddingSource | None) -> None:
        self.source = source
        self.statuses: list[tuple[int, str, str | None, str | None]] = []
        self.versions: list[str | None] = []

    def get_embedding_source(self, paper_id: int) -> EmbeddingSource | None:
        return self.source

    def report_embedding_status(
        self,
        paper_id: int,
        status: str,
        error_code: str | None = None,
        error_message: str | None = None,
        *,
        embedding_version: str,
    ) -> None:
        self.statuses.append((paper_id, status, error_code, error_message))
        self.versions.append(embedding_version)


class FixedProvider:
    model_id = "test-v1"

    def __init__(self, dimension: int = 512, fail: bool = False) -> None:
        self.dimension = dimension
        self.fail = fail

    def count_tokens(self, text: str) -> int:
        return len(text)

    def embed_documents(self, texts: list[str]) -> list[list[float]]:
        if self.fail:
            raise RuntimeError("model unavailable")
        return [[1.0] * self.dimension for _ in texts]

    def embed_query(self, text: str) -> list[float]:
        return [1.0] * self.dimension


class RecordingStore:
    def __init__(self, fail: bool = False) -> None:
        self.fail = fail
        self.replacements = []
        self.deleted: list[int] = []

    def replace_paper_chunks(self, chunks, vectors, model_id: str) -> None:
        self.replacements.append((chunks, vectors, model_id))
        if self.fail:
            raise RuntimeError("insert failed")

    def delete_paper(self, paper_id: int) -> None:
        self.deleted.append(paper_id)


class FailingTokenizerProvider(FixedProvider):
    def count_tokens(self, text: str) -> int:
        raise RuntimeError("tokenizer unavailable")


class UnavailableBackend(RecordingBackend):
    def get_embedding_source(self, paper_id: int) -> EmbeddingSource | None:
        raise ConnectionError("backend unavailable")


def source() -> EmbeddingSource:
    return EmbeddingSource(
        paper_id=4001,
        knowledge_base_id=3001,
        embedding_status="PENDING",
        embedding_version=None,
        paragraphs=(
            SourceParagraph(7001, 1, 0, "A traceable paragraph."),
        ),
    )


def message() -> EmbeddingTaskMessage:
    return EmbeddingTaskMessage(4001, 3001, "bge-small-zh-v1.5-v1")


def test_embedding_worker_replaces_chunks_and_reports_success() -> None:
    backend = RecordingBackend(source())
    store = RecordingStore()

    EmbeddingWorker(backend, FixedProvider(), store, expected_dimension=512).handle(message())

    assert [status[1] for status in backend.statuses] == ["PROCESSING", "SUCCEEDED"]
    assert backend.versions == ["bge-small-zh-v1.5-v1", "bge-small-zh-v1.5-v1"]
    assert len(store.replacements) == 1
    chunks, vectors, model_id = store.replacements[0]
    assert chunks[0].paragraph_ids == (7001,)
    assert len(vectors[0]) == 512
    assert model_id == "bge-small-zh-v1.5-v1"


def test_embedding_worker_skips_redelivered_successful_version() -> None:
    backend = RecordingBackend(EmbeddingSource(
        paper_id=4001,
        knowledge_base_id=3001,
        paragraphs=(SourceParagraph(7001, 1, 0, "A traceable paragraph."),),
        embedding_status="SUCCEEDED",
        embedding_version="bge-small-zh-v1.5-v1",
    ))
    store = RecordingStore()

    EmbeddingWorker(backend, FixedProvider(fail=True), store, expected_dimension=512).handle(message())

    assert backend.statuses == []
    assert backend.versions == []
    assert store.replacements == []
    assert store.deleted == []


def test_emb_unit_002_dimension_mismatch_stops_before_milvus_write() -> None:
    backend = RecordingBackend(source())
    store = RecordingStore()

    EmbeddingWorker(backend, FixedProvider(dimension=3), store, expected_dimension=512).handle(message())

    assert store.replacements == []
    assert backend.statuses[-1][1:] == (
        "FAILED",
        "EMB_DIMENSION_MISMATCH",
        "Expected 512 dimensions, received 3.",
    )


def test_embedding_worker_reports_source_not_found() -> None:
    backend = RecordingBackend(None)
    store = RecordingStore()

    EmbeddingWorker(backend, FixedProvider(), store, expected_dimension=512).handle(message())

    assert store.replacements == []
    assert backend.statuses[-1][1] == "FAILED"
    assert backend.statuses[-1][2] == "EMB_SOURCE_NOT_FOUND"


def test_embedding_worker_does_not_ack_transient_source_failure_as_missing() -> None:
    backend = UnavailableBackend(None)

    with pytest.raises(ConnectionError, match="backend unavailable"):
        EmbeddingWorker(
            backend,
            FixedProvider(),
            RecordingStore(),
            expected_dimension=512,
        ).handle(message())

    assert backend.statuses == []


def test_embedding_worker_cleans_old_vectors_when_paragraphs_are_blank() -> None:
    backend = RecordingBackend(EmbeddingSource(
        paper_id=4001,
        knowledge_base_id=3001,
        embedding_status="PENDING",
        embedding_version=None,
        paragraphs=(SourceParagraph(7001, 1, 0, "   "),),
    ))
    store = RecordingStore()

    EmbeddingWorker(backend, FixedProvider(), store, expected_dimension=512).handle(message())

    assert store.deleted == [4001]
    assert store.replacements == []
    assert backend.statuses[-1][1:3] == ("FAILED", "EMB_SOURCE_NOT_FOUND")


def test_embedding_worker_maps_model_failure() -> None:
    backend = RecordingBackend(source())
    store = RecordingStore()

    EmbeddingWorker(backend, FixedProvider(fail=True), store, expected_dimension=512).handle(message())

    assert store.replacements == []
    assert backend.statuses[-1][1:] == (
        "FAILED",
        "EMB_MODEL_FAILED",
        "model unavailable",
    )


def test_embedding_worker_maps_tokenizer_failure() -> None:
    backend = RecordingBackend(source())
    store = RecordingStore()

    EmbeddingWorker(backend, FailingTokenizerProvider(), store, expected_dimension=512).handle(message())

    assert store.replacements == []
    assert backend.statuses[-1][1:] == (
        "FAILED",
        "EMB_MODEL_FAILED",
        "tokenizer unavailable",
    )


def test_embedding_worker_cleans_failed_milvus_write() -> None:
    backend = RecordingBackend(source())
    store = RecordingStore(fail=True)

    EmbeddingWorker(backend, FixedProvider(), store, expected_dimension=512).handle(message())

    assert store.deleted == [4001]
    assert backend.statuses[-1][1:] == (
        "FAILED",
        "EMB_MILVUS_FAILED",
        "insert failed",
    )
