from fastapi import FastAPI
from fastapi.testclient import TestClient
import pytest

from app.api.retrieval import get_retrieval_service, router
from app.embedding.models import SearchHit
from app.retrieval.service import RetrievalService


class QueryProvider:
    model_id = "test-v1"
    dimension = 4

    def count_tokens(self, text: str) -> int:
        return len(text)

    def embed_documents(self, texts: list[str]) -> list[list[float]]:
        return []

    def embed_query(self, text: str) -> list[float]:
        assert text == "used dataset"
        return [1.0, 0.0, 0.0, 0.0]


class RecordingSearchStore:
    def __init__(self) -> None:
        self.calls = []

    def search(self, knowledge_base_id: int, vector: list[float], top_k: int):
        self.calls.append((knowledge_base_id, vector, top_k))
        return [
            SearchHit("low", "low score", 0.2, 4002, 8001, (8001,), 2),
            SearchHit("high", "high score", 0.9, 4001, 7001, (7001, 7002), 1),
        ]


@pytest.fixture(autouse=True)
def internal_token(monkeypatch) -> None:
    monkeypatch.setenv("PAPERX_INTERNAL_TOKEN", "test-internal-token")


def test_retrieval_service_filters_by_knowledge_base_and_sorts_scores() -> None:
    store = RecordingSearchStore()
    service = RetrievalService(QueryProvider(), store, expected_dimension=4)

    hits = service.search(3001, "used dataset", 5)

    assert store.calls == [(3001, [1.0, 0.0, 0.0, 0.0], 5)]
    assert [hit.chunk_id for hit in hits] == ["high", "low"]


def make_client(store: RecordingSearchStore | None = None) -> TestClient:
    store = store or RecordingSearchStore()
    service = RetrievalService(QueryProvider(), store, expected_dimension=4)
    app = FastAPI()
    app.include_router(router)
    app.dependency_overrides[get_retrieval_service] = lambda: service
    return TestClient(app)


def test_retrieval_api_requires_internal_token() -> None:
    response = make_client().post(
        "/api/v1/retrieval/search",
        json={"knowledgeBaseId": 3001, "query": "used dataset", "topK": 5},
    )

    assert response.status_code == 401


def test_retrieval_auth_runs_before_service_construction() -> None:
    calls = 0

    def build_service() -> RetrievalService:
        nonlocal calls
        calls += 1
        return RetrievalService(QueryProvider(), RecordingSearchStore(), expected_dimension=4)

    app = FastAPI()
    app.include_router(router)
    app.dependency_overrides[get_retrieval_service] = build_service

    response = TestClient(app).post(
        "/api/v1/retrieval/search",
        json={"knowledgeBaseId": 3001, "query": "used dataset", "topK": 5},
    )

    assert response.status_code == 401
    assert calls == 0


def test_retrieval_api_returns_traceable_camel_case_results() -> None:
    store = RecordingSearchStore()
    response = make_client(store).post(
        "/api/v1/retrieval/search",
        headers={"X-PaperX-Internal-Token": "test-internal-token"},
        json={"knowledgeBaseId": 3001, "query": "used dataset", "topK": 2},
    )

    assert response.status_code == 200
    assert store.calls[0][0] == 3001
    assert response.json()["results"][0] == {
        "chunkId": "high",
        "text": "high score",
        "score": 0.9,
        "paperId": 4001,
        "paragraphId": 7001,
        "paragraphIds": [7001, 7002],
        "pageNo": 1,
    }


def test_retrieval_api_rejects_blank_query_and_out_of_range_top_k() -> None:
    client = make_client()
    headers = {"X-PaperX-Internal-Token": "test-internal-token"}

    blank = client.post(
        "/api/v1/retrieval/search",
        headers=headers,
        json={"knowledgeBaseId": 3001, "query": "   ", "topK": 5},
    )
    too_many = client.post(
        "/api/v1/retrieval/search",
        headers=headers,
        json={"knowledgeBaseId": 3001, "query": "used dataset", "topK": 21},
    )

    assert blank.status_code == 422
    assert too_many.status_code == 422


def test_retrieval_api_rejects_wrong_internal_token() -> None:
    response = make_client().post(
        "/api/v1/retrieval/search",
        headers={"X-PaperX-Internal-Token": "wrong-token"},
        json={"knowledgeBaseId": 3001, "query": "used dataset"},
    )

    assert response.status_code == 401
