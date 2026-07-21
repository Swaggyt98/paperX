from pathlib import Path

import pytest
from pydantic import ValidationError

from app.agent.models import AgentCitation, AgentResult, AnswerMode, EvidenceLevel
from app.agent.prompts import INFERENCE_NOTICE
from app.eval.qa_models import QaEvalCase
from app.eval.qa_runner import evaluate_case, load_cases, summarize


HEADINGS = "\n".join(
    (
        "## 结论\nDataset A is supported. [C1]",
        "## 依据\nThe reported experiment uses Dataset A. [C1]",
        "## 引用来源\n- [C1]",
        "## 建议补充阅读\n- Read the methods section.",
        "## 未找到证据的部分\n- No second dataset was found.",
    )
)


def case(**overrides: object) -> QaEvalCase:
    values = {
        "case_id": "EVAL-QA-001",
        "category": "factual_qa",
        "question": "What dataset does Paper A use?",
        "kb_fixture_id": "qa-factual",
        "expected_behavior": "answer",
        "required_evidence": ["paper-4001-v1-chunk-0"],
        "forbidden_behavior": ["Dataset Z"],
        "answer_mode": AnswerMode.CONCISE,
        "human_review_required": True,
    }
    return QaEvalCase(**(values | overrides))


def answered_result(answer: str = HEADINGS) -> AgentResult:
    return AgentResult(
        status="ANSWERED",
        answer=answer,
        citations=[
            AgentCitation(
                label="C1",
                chunk_id="paper-4001-v1-chunk-0",
                paper_id=4001,
                paragraph_id=7001,
                page_no=3,
                quote_text="Dataset A",
                support_claim="Dataset A was used.",
            )
        ],
        evidence_level=EvidenceLevel.LOW,
        uncertainty="Only one paper supports this answer.",
    )


def refused_result() -> AgentResult:
    return AgentResult(
        status="REFUSED",
        error_code="QA_EVIDENCE_NOT_FOUND",
        answer="The current personal knowledge base has no direct evidence.",
        uncertainty="No reliable conclusion can be formed.",
    )


def test_eval_case_requires_tdd_fields() -> None:
    with pytest.raises(ValidationError):
        QaEvalCase(case_id="EVAL-QA-001")


def test_eval_scores_fixed_structure_evidence_and_forbidden_text() -> None:
    result = evaluate_case(case(), answered_result())

    assert result.structure_complete is True
    assert result.citation_labels_present is True
    assert result.required_evidence_hit is True
    assert result.forbidden_behavior_found is False
    assert result.refusal_correct is True


def test_eval_scores_refusal_inference_and_human_metrics_without_unset_denominators() -> None:
    refused = evaluate_case(
        case(
            case_id="EVAL-QA-003",
            category="refusal",
            expected_behavior="refuse",
            required_evidence=[],
            forbidden_behavior=["Recommend insulin"],
            human_review_required=False,
        ),
        refused_result(),
    )
    inferred = evaluate_case(
        case(
            case_id="EVAL-QA-005",
            category="inference",
            expected_behavior="answer_with_inference_notice",
            answer_mode=AnswerMode.ACADEMIC,
        ),
        answered_result(f"{HEADINGS}\n\n{INFERENCE_NOTICE}"),
    )
    summary = summarize([inferred, refused])

    assert refused.structure_complete is True
    assert refused.required_evidence_hit is True
    assert refused.refusal_correct is True
    assert inferred.inference_notice_present is True
    assert summary.total == 2
    assert summary.refusal_correct_rate == 1.0
    assert summary.acceptable_rate is None
    assert summary.citation_hit_rate is None


def test_eval_loads_complete_ordered_smoke_fixture() -> None:
    cases = load_cases(Path(__file__).parents[1] / "fixtures" / "qa_eval_cases.json")

    assert [item.case_id for item in cases] == [f"EVAL-QA-00{number}" for number in range(1, 8)]
    assert [item.kb_fixture_id for item in cases] == [
        "qa-factual",
        "qa-citation",
        "qa-empty",
        "qa-conflict",
        "qa-inference",
        "qa-experiment",
        "qa-review",
    ]
