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
    evidence_level_consistent: bool | None = None
    human_behavior_correct: bool | None = None


class QaEvalSummary(BaseModel):
    total: int
    expert_case_count_met: bool
    structure_complete_rate: float | None
    citation_labels_present_rate: float | None
    required_evidence_hit_rate: float | None
    forbidden_behavior_free_rate: float | None
    refusal_correct_rate: float | None
    refusal_threshold_met: bool | None
    inference_notice_rate: float | None
    inference_threshold_met: bool | None
    conflict_handling_rate: float | None
    conflict_threshold_met: bool | None
    behavior_correct_rate: float | None
    acceptable_rate: float | None
    citation_hit_rate: float | None
    evidence_level_consistency_rate: float | None
    acceptable_threshold_met: bool | None
    citation_threshold_met: bool | None
    evidence_level_threshold_met: bool | None
    human_review_complete: bool
    quality_gate_passed: bool


class QaEvalRunMetadata(BaseModel):
    knowledge_base_id: int
    session_id_base: int
    case_payload_sha256: str
    model: str
    llm_host: str
    embedding_model: str
    prompt_version: str
    retrieval_top_k: int
    started_at: str


class QaEvalObservation(BaseModel):
    case_id: str
    status: Literal["ANSWERED", "REFUSED", "FAILED"]
    answer: str
    citations: list[dict[str, object]]
    retrieval_chunk_ids: list[str]
    evidence_level: str | None
    error_code: str | None
    elapsed_ms: int


class QaEvalReport(BaseModel):
    metadata: QaEvalRunMetadata
    observations: list[QaEvalObservation]
    results: list[QaEvalResult]
    summary: QaEvalSummary
