from typing import Protocol

from app.embedding.chunker import chunk_paragraphs
from app.embedding.models import EmbeddingSource, EmbeddingTaskMessage, PaperChunk
from app.embedding.provider import EmbeddingProvider


class EmbeddingBackendClient(Protocol):
    def get_embedding_source(self, paper_id: int) -> EmbeddingSource | None:
        """Fetch ordered paragraphs with database identifiers."""

    def report_embedding_status(
        self,
        paper_id: int,
        status: str,
        error_code: str | None = None,
        error_message: str | None = None,
    ) -> None:
        """Report indexing status to the backend."""


class ChunkStore(Protocol):
    def replace_paper_chunks(
        self,
        chunks: list[PaperChunk],
        vectors: list[list[float]],
        model_id: str,
    ) -> None:
        """Replace all chunks for one paper."""

    def delete_paper(self, paper_id: int) -> None:
        """Delete all chunks belonging to a paper."""


class EmbeddingWorker:
    def __init__(
        self,
        backend: EmbeddingBackendClient,
        provider: EmbeddingProvider,
        store: ChunkStore,
        expected_dimension: int,
    ) -> None:
        self._backend = backend
        self._provider = provider
        self._store = store
        self._expected_dimension = expected_dimension

    def handle(self, message: EmbeddingTaskMessage) -> None:
        self._backend.report_embedding_status(message.paper_id, "PROCESSING")
        source = self._backend.get_embedding_source(message.paper_id)
        if source is None or not source.paragraphs:
            self._fail(message.paper_id, "EMB_SOURCE_NOT_FOUND", "Paper paragraphs were not found.")
            return

        try:
            chunks = chunk_paragraphs(
                source.paper_id,
                source.knowledge_base_id,
                source.paragraphs,
                self._provider,
            )
        except Exception as exc:
            self._fail(message.paper_id, "EMB_MODEL_FAILED", str(exc))
            return
        if not chunks:
            try:
                self._store.delete_paper(message.paper_id)
            except Exception as exc:
                self._fail(message.paper_id, "EMB_MILVUS_FAILED", str(exc))
                return
            self._fail(
                message.paper_id,
                "EMB_SOURCE_NOT_FOUND",
                "Paper paragraphs did not contain indexable text.",
            )
            return
        try:
            vectors = self._provider.embed_documents([chunk.text for chunk in chunks])
        except Exception as exc:
            self._fail(message.paper_id, "EMB_MODEL_FAILED", str(exc))
            return

        received_dimension = next((len(vector) for vector in vectors if len(vector) != self._expected_dimension), None)
        if len(vectors) != len(chunks):
            self._fail(
                message.paper_id,
                "EMB_DIMENSION_MISMATCH",
                f"Expected {len(chunks)} vectors, received {len(vectors)}.",
            )
            return
        if received_dimension is not None:
            self._fail(
                message.paper_id,
                "EMB_DIMENSION_MISMATCH",
                f"Expected {self._expected_dimension} dimensions, received {received_dimension}.",
            )
            return

        try:
            self._store.replace_paper_chunks(chunks, vectors, message.embedding_version)
        except Exception as exc:
            try:
                self._store.delete_paper(message.paper_id)
            except Exception:
                pass
            self._fail(message.paper_id, "EMB_MILVUS_FAILED", str(exc))
            return

        self._backend.report_embedding_status(message.paper_id, "SUCCEEDED")

    def _fail(self, paper_id: int, error_code: str, error_message: str) -> None:
        self._backend.report_embedding_status(
            paper_id,
            "FAILED",
            error_code,
            error_message,
        )
