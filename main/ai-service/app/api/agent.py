from functools import lru_cache
import logging
import re
from time import monotonic
from typing import Annotated, Literal

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field, field_validator

from app.agent.graph import AgentWorkflow, build_agent_graph
from app.agent.models import AgentResult, AnswerMode, InvalidAgentOutput
from app.agent.nodes import AGENT_RETRIEVAL_TOP_K, AgentNodes
from app.agent.provider import OpenAICompatibleLLMProvider
from app.api.dependencies import require_internal_token
from app.api.retrieval import get_retrieval_service
from app.core.settings import Settings


logger = logging.getLogger(__name__)


class AgentAnswerRequest(BaseModel):
    sessionId: int = Field(gt=0)
    knowledgeBaseId: int = Field(gt=0)
    question: str = Field(min_length=1, max_length=4000)
    answerMode: AnswerMode

    @field_validator("question")
    @classmethod
    def question_must_not_be_blank(cls, value: str) -> str:
        if not value.strip():
            raise ValueError("Question must not be blank.")
        return value.strip()


class AgentCitationResponse(BaseModel):
    label: str
    chunkId: str
    paperId: int
    paragraphId: int
    pageNo: int
    quoteText: str
    supportClaim: str


class RetrievedPaperResponse(BaseModel):
    paperId: int
    score: float


class RetrievalHitResponse(BaseModel):
    chunkId: str
    paperId: int
    paragraphIds: list[int]


class RetrievalMetadataResponse(BaseModel):
    chunkIds: list[str]
    hits: list[RetrievalHitResponse]
    topK: int
    fallbackUsed: Literal[False] = False


class ReviewBucketResponse(BaseModel):
    bucketType: str
    label: str
    summary: str
    chunkIds: list[str]
    paperIds: list[int]


class AgentAnswerResponse(BaseModel):
    status: Literal["ANSWERED", "REFUSED"]
    answer: str
    citations: list[AgentCitationResponse]
    evidenceLevel: str | None
    retrievedPapers: list[RetrievedPaperResponse]
    uncertainty: str
    errorCode: str | None
    missingEvidence: list[str]
    suggestedPaperDirections: list[str]
    retrieval: RetrievalMetadataResponse
    reviewBuckets: list[ReviewBucketResponse]


@lru_cache
def get_agent_workflow() -> AgentWorkflow:
    try:
        settings = Settings()
        if not settings.llm_api_key.strip() or not settings.llm_model.strip():
            raise RuntimeError("LLM_API_KEY and LLM_MODEL must be configured.")
        provider = OpenAICompatibleLLMProvider(
            model=settings.llm_model,
            api_key=settings.llm_api_key,
            base_url=settings.llm_base_url,
            timeout=settings.llm_timeout_seconds,
        )
        nodes = AgentNodes(get_retrieval_service(), provider)
        return AgentWorkflow(build_agent_graph(nodes))
    except Exception as exc:
        logger.error(
            "qa_agent_failed stage=initialization error_type=%s",
            type(exc).__name__,
        )
        raise HTTPException(
            status_code=502,
            detail={"code": "QA_MODEL_FAILED", "message": "Agent provider failed."},
        ) from exc


router = APIRouter(
    prefix="/api/v1/agent",
    tags=["agent"],
    dependencies=[Depends(require_internal_token)],
)


@router.post("/answer", response_model=AgentAnswerResponse)
def answer(
    request: AgentAnswerRequest,
    workflow: Annotated[AgentWorkflow, Depends(get_agent_workflow)],
) -> AgentAnswerResponse:
    started = monotonic()
    try:
        result = workflow.invoke(
            request.sessionId,
            request.knowledgeBaseId,
            request.question,
            request.answerMode,
        )
        return _response(result)
    except InvalidAgentOutput as exc:
        logger.warning(
            "qa_agent_failed stage=workflow session_id=%s knowledge_base_id=%s code=QA_RESPONSE_INVALID error_type=%s validation_reason=%s elapsed_ms=%s",
            request.sessionId,
            request.knowledgeBaseId,
            type(exc).__name__,
            _validation_reason(exc),
            round((monotonic() - started) * 1000),
        )
        raise HTTPException(
            status_code=502,
            detail={"code": "QA_RESPONSE_INVALID", "message": str(exc)},
        ) from exc
    except Exception as exc:
        logger.error(
            "qa_agent_failed stage=workflow session_id=%s knowledge_base_id=%s code=QA_MODEL_FAILED error_type=%s status=%s elapsed_ms=%s",
            request.sessionId,
            request.knowledgeBaseId,
            type(exc).__name__,
            _exception_status(exc),
            round((monotonic() - started) * 1000),
        )
        raise HTTPException(
            status_code=502,
            detail={"code": "QA_MODEL_FAILED", "message": "Agent provider failed."},
        ) from exc


def _validation_reason(exc: InvalidAgentOutput) -> str:
    reason = re.sub(r"[^a-z0-9]+", "_", str(exc).casefold()).strip("_")
    return reason[:80] or "unspecified"


def _exception_status(exc: Exception) -> int | None:
    direct = getattr(exc, "status_code", None)
    if isinstance(direct, int):
        return direct
    response = getattr(exc, "response", None)
    nested = getattr(response, "status_code", None)
    return nested if isinstance(nested, int) else None


def _response(result: AgentResult) -> AgentAnswerResponse:
    return AgentAnswerResponse(
        status=result.status,
        answer=result.answer,
        citations=[
            AgentCitationResponse(
                label=citation.label,
                chunkId=citation.chunk_id,
                paperId=citation.paper_id,
                paragraphId=citation.paragraph_id,
                pageNo=citation.page_no,
                quoteText=citation.quote_text,
                supportClaim=citation.support_claim,
            )
            for citation in result.citations
        ],
        evidenceLevel=result.evidence_level.value if result.evidence_level else None,
        retrievedPapers=[
            RetrievedPaperResponse(paperId=paper.paper_id, score=paper.score)
            for paper in result.retrieved_papers
        ],
        uncertainty=result.uncertainty,
        errorCode=result.error_code,
        missingEvidence=result.missing_evidence,
        suggestedPaperDirections=result.suggested_paper_directions,
        retrieval=RetrievalMetadataResponse(
            chunkIds=result.retrieval_chunk_ids,
            hits=[
                RetrievalHitResponse(
                    chunkId=mapping.chunk_id,
                    paperId=mapping.paper_id,
                    paragraphIds=mapping.paragraph_ids,
                )
                for mapping in result.retrieval_mappings
            ],
            topK=AGENT_RETRIEVAL_TOP_K,
        ),
        reviewBuckets=[
            ReviewBucketResponse(
                bucketType=bucket.bucket_type,
                label=bucket.label,
                summary=bucket.summary,
                chunkIds=bucket.chunk_ids,
                paperIds=bucket.paper_ids,
            )
            for bucket in result.review_buckets
        ],
    )
