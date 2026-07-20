from app.embedding.provider import EmbeddingProvider


class ConstantProvider:
    def __init__(self, value: float) -> None:
        self.model_id = f"constant-{value}"
        self.dimension = 2
        self._value = value

    def count_tokens(self, text: str) -> int:
        return len(text.split())

    def embed_documents(self, texts: list[str]) -> list[list[float]]:
        return [[self._value, self._value] for _ in texts]

    def embed_query(self, text: str) -> list[float]:
        return [self._value, self._value]


def use_provider(provider: EmbeddingProvider) -> tuple[str, list[list[float]], list[float]]:
    return (
        provider.model_id,
        provider.embed_documents(["paper"]),
        provider.embed_query("question"),
    )


def test_emb_unit_001_embedding_provider_is_replaceable() -> None:
    assert use_provider(ConstantProvider(1.0)) == (
        "constant-1.0",
        [[1.0, 1.0]],
        [1.0, 1.0],
    )
    assert use_provider(ConstantProvider(2.0)) == (
        "constant-2.0",
        [[2.0, 2.0]],
        [2.0, 2.0],
    )
