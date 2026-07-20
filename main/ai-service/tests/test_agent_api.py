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
)
from app.api.agent import get_agent_workflow, router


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
    )


def make_client(workflow: RecordingWorkflow) -> TestClient:
    app = FastAPI()
    app.include_router(router)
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
    assert workflow.calls == [(6101, 3001, "What dataset?", AnswerMode.CONCISE)]


@pytest.mark.parametrize(
    "body",
    [
        request_body(question=""),
        request_body(question="x" * 4001),
        request_body(answerMode="unsupported"),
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


def test_agent_auth_runs_before_workflow_construction() -> None:
    workflow = RecordingWorkflow(answered_result())

    response = make_client(workflow).post("/api/v1/agent/answer", json=request_body())

    assert response.status_code == 401
    assert workflow.calls == []


def test_agent_api_rejects_wrong_internal_token() -> None:
    workflow = RecordingWorkflow(answered_result())

    response = make_client(workflow).post(
        "/api/v1/agent/answer",
        headers={"X-PaperX-Internal-Token": "wrong-token"},
        json=request_body(),
    )

    assert response.status_code == 401
    assert workflow.calls == []


def test_agent_api_maps_provider_failure_without_provider_message() -> None:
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


def test_agent_api_maps_invalid_agent_output() -> None:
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
