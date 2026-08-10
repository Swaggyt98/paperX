from fastapi import FastAPI
from fastapi.testclient import TestClient
import pytest

from app.agent.models import (
    AgentCitation,
    AgentResult,
    AnswerMode,
    EvidenceLevel,
    InvalidAgentOutput,
    RetrievedPaper,
    ReviewBucket,
)
from app.agent.graph import AgentWorkflow
from app.agent.provider import OpenAICompatibleLLMProvider
from app.api import agent as agent_api
from app.api.agent import get_agent_workflow, router
from app.embedding.models import SearchHit


class RecordingWorkflow:
    def __init__(self, result: AgentResult | Exception) -> None:
        self.result = result
        self.calls: list[tuple[int, int, str, AnswerMode]] = []

    def invoke(
        self,
        session_id: int,
        knowledge_base_id: int,
        question: str,
        answer_mode: AnswerMode,
    ) -> AgentResult:
        self.calls.append((session_id, knowledge_base_id, question, answer_mode))
        if isinstance(self.result, Exception):
            raise self.result
        return self.result


@pytest.fixture(autouse=True)
def internal_token(monkeypatch) -> None:
    monkeypatch.setenv("PAPERX_INTERNAL_TOKEN", "test-internal-token")


def answered_result() -> AgentResult:
    return AgentResult(
        status="ANSWERED",
        answer="Dataset A was used.",
        citations=[
            AgentCitation(
                label="C1",
                chunk_id="paper-4001-v1-chunk-0",
                paper_id=4001,
                paragraph_id=7001,
                page_no=3,
                quote_text="Dataset A supports the conclusion.",
                support_claim="Dataset A was used.",
            )
        ],
        evidence_level=EvidenceLevel.HIGH,
        retrieved_papers=[RetrievedPaper(paper_id=4001, score=0.82)],
        uncertainty="Only one paper supports this answer.",
        retrieval_chunk_ids=["paper-4001-v1-chunk-0"],
        retrieval_mappings=[
            {
                "chunk_id": "paper-4001-v1-chunk-0",
                "paper_id": 4001,
                "paragraph_ids": [7001, 7002],
            }
        ],
        review_buckets=[
            ReviewBucket(
                bucket_type="method",
                label="contrastive route",
                summary="Grouped by cited method evidence.",
                chunk_ids=["paper-4001-v1-chunk-0"],
                paper_ids=[4001],
            )
        ],
    )


def refused_result() -> AgentResult:
    return AgentResult(
        status="REFUSED",
        error_code="QA_EVIDENCE_NOT_FOUND",
        answer="No direct evidence was found.",
        uncertainty="The knowledge base cannot support a reliable answer.",
        missing_evidence=["A direct experiment result."],
        suggested_paper_directions=["Papers evaluating the dataset."],
        retrieved_papers=[RetrievedPaper(paper_id=4001, score=0.82)],
        retrieval_chunk_ids=["paper-4001-v1-chunk-0"],
        retrieval_mappings=[
            {
                "chunk_id": "paper-4001-v1-chunk-0",
                "paper_id": 4001,
                "paragraph_ids": [7001, 7002],
            }
        ],
    )


def make_client(workflow: RecordingWorkflow | None = None) -> TestClient:
    app = FastAPI()
    app.include_router(router)
    if workflow is not None:
        app.dependency_overrides[get_agent_workflow] = lambda: workflow
    return TestClient(app)


def request_body(**overrides) -> dict:
    return {
        "sessionId": 6101,
        "knowledgeBaseId": 3001,
        "question": "What dataset?",
        "answerMode": "concise",
        **overrides,
    }


def test_agent_api_returns_camel_case_answer_contract() -> None:
    workflow = RecordingWorkflow(answered_result())

    response = make_client(workflow).post(
        "/api/v1/agent/answer",
        headers={"X-PaperX-Internal-Token": "test-internal-token"},
        json=request_body(),
    )

    assert response.status_code == 200
    assert response.json()["status"] == "ANSWERED"
    assert response.json()["citations"][0]["chunkId"] == "paper-4001-v1-chunk-0"
    assert response.json()["retrieval"]["topK"] == 8
    assert response.json()["retrieval"]["fallbackUsed"] is False
    assert response.json()["retrieval"]["hits"] == [
        {
            "chunkId": "paper-4001-v1-chunk-0",
            "paperId": 4001,
            "paragraphIds": [7001, 7002],
        }
    ]
    assert response.json()["reviewBuckets"] == [
        {
            "bucketType": "method",
            "label": "contrastive route",
            "summary": "Grouped by cited method evidence.",
            "chunkIds": ["paper-4001-v1-chunk-0"],
            "paperIds": [4001],
        }
    ]
    assert workflow.calls == [(6101, 3001, "What dataset?", AnswerMode.CONCISE)]


def test_agent_api_serializes_refusal_contract() -> None:
    response = make_client(RecordingWorkflow(refused_result())).post(
        "/api/v1/agent/answer",
        headers={"X-PaperX-Internal-Token": "test-internal-token"},
        json=request_body(),
    )

    assert response.status_code == 200
    assert response.json()["status"] == "REFUSED"
    assert response.json()["errorCode"] == "QA_EVIDENCE_NOT_FOUND"
    assert response.json()["citations"] == []
    assert response.json()["missingEvidence"] == ["A direct experiment result."]
    assert response.json()["suggestedPaperDirections"] == ["Papers evaluating the dataset."]
    assert response.json()["retrievedPapers"] == [{"paperId": 4001, "score": 0.82}]


@pytest.mark.parametrize(
    "body",
    [
        request_body(question=""),
        request_body(question="   "),
        request_body(question="x" * 4001),
        request_body(answerMode="unsupported"),
        request_body(sessionId=0),
        request_body(knowledgeBaseId=-1),
    ],
)
def test_agent_api_rejects_invalid_request(body: dict) -> None:
    workflow = RecordingWorkflow(answered_result())

    response = make_client(workflow).post(
        "/api/v1/agent/answer",
        headers={"X-PaperX-Internal-Token": "test-internal-token"},
        json=body,
    )

    assert response.status_code == 422
    assert workflow.calls == []


@pytest.mark.parametrize("headers", [{}, {"X-PaperX-Internal-Token": "wrong-token"}])
def test_agent_auth_runs_before_workflow_resolution(headers: dict[str, str]) -> None:
    resolved = False

    def fail_if_resolved() -> AgentWorkflow:
        nonlocal resolved
        resolved = True
        raise AssertionError("workflow must not resolve before token authentication")

    app = FastAPI()
    app.include_router(router)
    app.dependency_overrides[get_agent_workflow] = fail_if_resolved

    response = TestClient(app).post("/api/v1/agent/answer", headers=headers, json=request_body())

    assert response.status_code == 401
    assert resolved is False


def test_agent_api_maps_provider_failure_without_provider_message(caplog) -> None:
    workflow = RecordingWorkflow(RuntimeError("provider secret failure"))

    response = make_client(workflow).post(
        "/api/v1/agent/answer",
        headers={"X-PaperX-Internal-Token": "test-internal-token"},
        json=request_body(),
    )

    assert response.status_code == 502
    assert response.json()["detail"] == {
        "code": "QA_MODEL_FAILED",
        "message": "Agent provider failed.",
    }
    assert "qa_agent_failed stage=workflow session_id=6101" in caplog.text
    assert "provider secret failure" not in caplog.text
    assert "What dataset?" not in caplog.text


def test_agent_api_maps_workflow_construction_failure_without_provider_message(monkeypatch) -> None:
    settings = agent_api.Settings(llm_api_key="test-key", llm_model="test-model")
    monkeypatch.setattr(agent_api, "Settings", lambda: settings)
    get_agent_workflow.cache_clear()

    def fail_provider(*args, **kwargs):
        raise RuntimeError("provider secret failure")

    monkeypatch.setattr(agent_api, "OpenAICompatibleLLMProvider", fail_provider)
    response = make_client().post(
        "/api/v1/agent/answer",
        headers={"X-PaperX-Internal-Token": "test-internal-token"},
        json=request_body(),
    )
    get_agent_workflow.cache_clear()

    assert response.status_code == 502
    assert response.json()["detail"] == {
        "code": "QA_MODEL_FAILED",
        "message": "Agent provider failed.",
    }


def test_agent_api_maps_invalid_agent_output(caplog) -> None:
    workflow = RecordingWorkflow(InvalidAgentOutput("unknown citation chunk ID"))

    response = make_client(workflow).post(
        "/api/v1/agent/answer",
        headers={"X-PaperX-Internal-Token": "test-internal-token"},
        json=request_body(),
    )

    assert response.status_code == 502
    assert response.json()["detail"] == {
        "code": "QA_RESPONSE_INVALID",
        "message": "unknown citation chunk ID",
    }
    assert "validation_reason=unknown_citation_chunk_id" in caplog.text
    assert "What dataset?" not in caplog.text


def test_agent_api_maps_provider_structured_output_validation_failure() -> None:
    class InvalidStructuredChatModel:
        def with_structured_output(
            self, schema: type[object], *, method: str
        ) -> "InvalidStructuredChatModel":
            assert schema
            assert method
            return self

        def invoke(self, messages: object) -> dict:
            return {}

    provider = OpenAICompatibleLLMProvider(
        model="test-model",
        api_key="test-key",
        base_url="https://example.test/v1",
        timeout=60.0,
        chat_model=InvalidStructuredChatModel(),
    )

    class ProviderWorkflow:
        def invoke(self, session_id, knowledge_base_id, question, answer_mode):
            return provider.answer(
                question,
                answer_mode,
                EvidenceLevel.LOW,
                (SearchHit("chunk-1", "Dataset A.", 0.9, 1, 10, (10,), 1),),
            )

    response = make_client(ProviderWorkflow()).post(
        "/api/v1/agent/answer",
        headers={"X-PaperX-Internal-Token": "test-internal-token"},
        json=request_body(),
    )

    assert response.status_code == 502
    assert response.json()["detail"]["code"] == "QA_RESPONSE_INVALID"


def test_agent_api_uses_fixed_retrieval_top_k_when_environment_changes(monkeypatch) -> None:
    monkeypatch.setenv("QA_RETRIEVAL_TOP_K", "3")

    response = make_client(RecordingWorkflow(answered_result())).post(
        "/api/v1/agent/answer",
        headers={"X-PaperX-Internal-Token": "test-internal-token"},
        json=request_body(),
    )

    assert response.status_code == 200
    assert response.json()["retrieval"]["topK"] == 8
