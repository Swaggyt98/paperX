from typing import Literal

from pydantic import BaseModel

from app.agent.models import AnswerMode


QaEvalCategory = Literal[
    "factual_qa",
    "citation",
    "refusal",
    "conflict",
    "inference",
    "experiment_design",
    "review",
]


class QaEvalCase(BaseModel):
    case_id: str
    category: QaEvalCategory
    question: str
    kb_fixture_id: str
    expected_behavior: str
    required_evidence: list[str]
    forbidden_behavior: list[str]
    answer_mode: AnswerMode
    human_review_required: bool


class QaEvalResult(BaseModel):
    case_id: str
    category: QaEvalCategory
    structure_complete: bool
    citation_labels_present: bool
    required_evidence_hit: bool
    forbidden_behavior_found: bool
    refusal_correct: bool
    inference_notice_present: bool
    behavior_correct: bool
    acceptable: bool | None = None
    citation_hit: bool | None = None


class QaEvalSummary(BaseModel):
    total: int
    structure_complete_rate: float | None
    citation_labels_present_rate: float | None
    required_evidence_hit_rate: float | None
    forbidden_behavior_free_rate: float | None
    refusal_correct_rate: float | None
    inference_notice_rate: float | None
    behavior_correct_rate: float | None
    acceptable_rate: float | None
    citation_hit_rate: float | None
    acceptable_threshold_met: bool | None
    citation_threshold_met: bool | None
