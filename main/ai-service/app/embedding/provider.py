from typing import Protocol


class EmbeddingProvider(Protocol):
    model_id: str
    dimension: int

    def count_tokens(self, text: str) -> int:
        """Return the model token count for text."""

    def embed_documents(self, texts: list[str]) -> list[list[float]]:
        """Embed document chunks."""

    def embed_query(self, text: str) -> list[float]:
        """Embed a retrieval query."""


class SentenceTransformerEmbeddingProvider:
    def __init__(self, model_name: str, dimension: int) -> None:
        from sentence_transformers import SentenceTransformer

        self.model_id = model_name
        self.dimension = dimension
        self._model = SentenceTransformer(model_name)

    def count_tokens(self, text: str) -> int:
        return len(self._model.tokenizer.encode(text, add_special_tokens=True))

    def embed_documents(self, texts: list[str]) -> list[list[float]]:
        vectors = self._model.encode(texts, normalize_embeddings=True)
        return [vector.tolist() for vector in vectors]

    def embed_query(self, text: str) -> list[float]:
        vector = self._model.encode(text, normalize_embeddings=True)
        return vector.tolist()
