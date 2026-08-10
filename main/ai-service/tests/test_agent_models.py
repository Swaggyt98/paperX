import pytest
from pydantic import ValidationError

from app.agent.models import (
    AgentResult,
    AnswerDraft,
    AnswerMode,
    EvidenceLevel,
    ReviewBucket,
)


def test_answer_modes_match_tdd_contract() -> None:
    assert [mode.value for mode in AnswerMode] == [
        "concise",
        "detailed",
        "academic",
        "table_compare",
        "review",
        "experiment_design",
        "evidence_only",
    ]


def test_answer_draft_requires_conclusion_citations() -> None:
    with pytest.raises(ValidationError):
        AnswerDraft(
            conclusion="Supported claim",
            conclusion_citation_chunk_ids=[],
            sections=[],
            suggested_reading=[],
            unsupported_parts=[],
            uncertainty="",
            contains_inference=False,
        )


def test_answer_models_reject_blank_uncertainty() -> None:
    with pytest.raises(ValidationError):
        AnswerDraft(
            conclusion="Supported claim",
            conclusion_citation_chunk_ids=["chunk-1"],
            sections=[],
            suggested_reading=[],
            unsupported_parts=[],
            uncertainty="   ",
            contains_inference=False,
        )

    with pytest.raises(ValidationError):
        AgentResult(
            status="ANSWERED",
            answer="Supported claim.",
            citations=[],
            uncertainty="",
            evidence_level=EvidenceLevel.LOW,
        )


def test_refused_result_requires_no_evidence_code_and_no_citations() -> None:
    with pytest.raises(ValidationError):
        AgentResult(
            status="REFUSED",
            answer="No evidence.",
            citations=[],
            uncertainty="No direct evidence.",
        )

    refused = AgentResult(
        status="REFUSED",
        answer="No evidence.",
        citations=[],
        uncertainty="No direct evidence.",
        error_code="QA_EVIDENCE_NOT_FOUND",
    )

    assert refused.evidence_level is None


def test_answered_result_requires_an_evidence_level() -> None:
    with pytest.raises(ValidationError):
        AgentResult(
            status="ANSWERED",
            answer="Supported claim.",
            citations=[],
            uncertainty="",
        )

    answered = AgentResult(
        status="ANSWERED",
        answer="Supported claim.",
        citations=[],
        uncertainty="No additional uncertainty identified.",
        evidence_level=EvidenceLevel.LOW,
    )

    assert answered.status == "ANSWERED"


def test_review_bucket_requires_grounded_chunks_and_papers() -> None:
    with pytest.raises(ValidationError):
        ReviewBucket(
            bucket_type="method",
            label="contrastive route",
            summary="Grouped by method.",
            chunk_ids=[],
            paper_ids=[4001],
        )

    bucket = ReviewBucket(
        bucket_type="dataset",
        label="ImageNet",
        summary="Dataset evidence from retrieved papers.",
        chunk_ids=["paper-4001-v1-chunk-0"],
        paper_ids=[4001],
    )
    answered = AgentResult(
        status="ANSWERED",
        answer="Supported review.",
        citations=[],
        uncertainty="No additional uncertainty identified.",
        evidence_level=EvidenceLevel.HIGH,
        review_buckets=[bucket],
    )

    assert answered.review_buckets == [bucket]
