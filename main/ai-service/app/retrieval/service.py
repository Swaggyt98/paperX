from typing import Protocol

from app.embedding.models import SearchHit
from app.embedding.provider import EmbeddingProvider


class SearchStore(Protocol):
    def search(
        self,
        knowledge_base_id: int,
        vector: list[float],
        top_k: int,
    ) -> list[SearchHit]:
        """Search only within one knowledge base."""


class RetrievalService:
    def __init__(
        self,
        provider: EmbeddingProvider,
        store: SearchStore,
        expected_dimension: int,
    ) -> None:
        self._provider = provider
        self._store = store
        self._expected_dimension = expected_dimension

    def search(self, knowledge_base_id: int, query: str, top_k: int) -> list[SearchHit]:
        vector = self._provider.embed_query(query)
        if len(vector) != self._expected_dimension:
            raise ValueError(
                f"EMB_DIMENSION_MISMATCH: expected {self._expected_dimension}, received {len(vector)}"
            )
        hits = self._store.search(knowledge_base_id, vector, top_k)
        return sorted(hits, key=lambda hit: hit.score, reverse=True)
