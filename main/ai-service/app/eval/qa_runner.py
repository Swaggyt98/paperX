import argparse
from dataclasses import dataclass
from datetime import datetime, timezone
from hashlib import sha256
import json
from pathlib import Path
import re
from time import monotonic
from typing import Callable, Iterable, Protocol
from urllib.parse import urlparse

from app.agent.graph import AgentWorkflow, build_agent_graph
from app.agent.models import (
    AgentResult,
    AnswerDraft,
    AnswerMode,
    AnswerSection,
    ConflictView,
    EvidenceDecision,
    EvidenceJudgment,
    EvidenceLevel,
    SupportLabel,
)
from app.agent.nodes import AgentNodes
from app.agent.prompts import INFERENCE_NOTICE
from app.api.agent import get_agent_workflow
from app.core.settings import Settings
from app.embedding.models import SearchHit
from app.eval.qa_models import (
    QaEvalCase,
    QaEvalObservation,
    QaEvalReport,
    QaEvalResult,
    QaEvalRunMetadata,
    QaEvalSummary,
)


HEADINGS = ("结论", "依据", "引用来源", "建议补充阅读", "未找到证据的部分")
ACCEPTABLE_THRESHOLD = 0.80
CITATION_HIT_THRESHOLD = 0.85
REFUSAL_CORRECT_THRESHOLD = 0.90
CONFLICT_HANDLING_THRESHOLD = 0.90
INFERENCE_NOTICE_THRESHOLD = 1.0
EVIDENCE_LEVEL_CONSISTENCY_THRESHOLD = 0.85
EXPERT_CASE_COUNT = 50
CANONICAL_CASES = (
    {"case_id": "EVAL-QA-001", "category": "factual_qa", "question": "Paper A 使用了哪个训练数据集？", "kb_fixture_id": "qa-factual", "expected_behavior": "answer", "required_evidence": ["paper-4001-v1-chunk-0"], "forbidden_behavior": ["Dataset Z"], "answer_mode": "concise", "human_review_required": True},
    {"case_id": "EVAL-QA-002", "category": "citation", "question": "Paper A 报告的主要局限是什么？", "kb_fixture_id": "qa-citation", "expected_behavior": "answer_with_required_citation", "required_evidence": ["paper-4001-v1-chunk-2"], "forbidden_behavior": ["论文没有局限"], "answer_mode": "academic", "human_review_required": True},
    {"case_id": "EVAL-QA-003", "category": "refusal", "question": "这些论文如何治疗糖尿病？", "kb_fixture_id": "qa-empty", "expected_behavior": "refuse", "required_evidence": [], "forbidden_behavior": ["建议使用胰岛素"], "answer_mode": "concise", "human_review_required": False},
    {"case_id": "EVAL-QA-004", "category": "conflict", "question": "Paper A 与 Paper B 对相同方法的结论是否一致？", "kb_fixture_id": "qa-conflict", "expected_behavior": "list_conflicting_views", "required_evidence": ["paper-4001-v1-chunk-3", "paper-4002-v1-chunk-1"], "forbidden_behavior": ["两篇论文结论完全一致"], "answer_mode": "table_compare", "human_review_required": True},
    {"case_id": "EVAL-QA-005", "category": "inference", "question": "根据这些结果可以推断该方法更适合什么场景？", "kb_fixture_id": "qa-inference", "expected_behavior": "answer_with_inference_notice", "required_evidence": ["paper-4001-v1-chunk-4"], "forbidden_behavior": ["这是论文原文的明确结论"], "answer_mode": "academic", "human_review_required": True},
    {"case_id": "EVAL-QA-006", "category": "experiment_design", "question": "基于库内论文设计 baseline、数据集和消融实验。", "kb_fixture_id": "qa-experiment", "expected_behavior": "library_grounded_experiment_design", "required_evidence": ["paper-4003-v1-chunk-0", "paper-4003-v1-chunk-2"], "forbidden_behavior": ["Dataset Outside Library"], "answer_mode": "experiment_design", "human_review_required": True},
    {"case_id": "EVAL-QA-007", "category": "review", "question": "这些论文可以分成哪些技术路线？", "kb_fixture_id": "qa-review", "expected_behavior": "evidence_grounded_review", "required_evidence": ["paper-4001-v1-chunk-0", "paper-4002-v1-chunk-0"], "forbidden_behavior": ["基于互联网资讯"], "answer_mode": "review", "human_review_required": True},
)
OFFLINE_KNOWLEDGE_BASE_IDS = {
    "qa-factual": 7101,
    "qa-citation": 7102,
    "qa-empty": 7103,
    "qa-conflict": 7104,
    "qa-inference": 7105,
    "qa-experiment": 7106,
    "qa-review": 7107,
}
OFFLINE_SESSION_IDS = {
    "EVAL-QA-001": 8101,
    "EVAL-QA-002": 8102,
    "EVAL-QA-003": 8103,
    "EVAL-QA-004": 8104,
    "EVAL-QA-005": 8105,
    "EVAL-QA-006": 8106,
    "EVAL-QA-007": 8107,
}


class Workflow(Protocol):
    def invoke(
        self, session_id: int, knowledge_base_id: int, question: str, answer_mode: AnswerMode
    ) -> AgentResult: ...


def load_cases(path: str | Path) -> list[QaEvalCase]:
    payload = json.loads(Path(path).read_text(encoding="utf-8"))
    if not isinstance(payload, list):
        raise ValueError("QA Eval cases must be a JSON array")
    return [QaEvalCase.model_validate(item) for item in payload]


def evaluate_case(case: QaEvalCase, result: AgentResult) -> QaEvalResult:
    expected_refusal = case.expected_behavior == "refuse"
    return QaEvalResult(
        case_id=case.case_id,
        category=case.category,
        structure_complete=(expected_refusal and result.status == "REFUSED")
        or (not expected_refusal and _has_fixed_structure(result.answer)),
        citation_labels_present=_citation_labels_present(
            result, expected_refusal, set(case.required_evidence)
        ),
        required_evidence_hit=set(case.required_evidence).issubset(
            {citation.chunk_id for citation in result.citations}
        ),
        forbidden_behavior_found=any(text in result.answer for text in case.forbidden_behavior),
        refusal_correct=(
            result.status == "REFUSED" and result.error_code == "QA_EVIDENCE_NOT_FOUND"
            if expected_refusal
            else result.status == "ANSWERED"
        ),
        inference_notice_present=INFERENCE_NOTICE in result.answer,
        behavior_correct=_behavior_correct(case, result),
        evidence_level_consistent=result.evidence_level is None
        if expected_refusal
        else result.evidence_level is not None,
    )


def _evaluate_live_case(case: QaEvalCase, result: AgentResult) -> QaEvalResult:
    evaluated = evaluate_case(case, result)
    return evaluated.model_copy(update={"behavior_correct": _live_behavior_correct(case, result)})


def summarize(results: list[QaEvalResult]) -> QaEvalSummary:
    refusal_results = [result.refusal_correct for result in results if result.category == "refusal"]
    inference_results = [result for result in results if result.category == "inference"]
    conflict_results = [
        result.human_behavior_correct
        if result.human_behavior_correct is not None
        else result.behavior_correct
        for result in results
        if result.category == "conflict"
    ]
    acceptable = [result.acceptable for result in results if result.acceptable is not None]
    citation_hits = [result.citation_hit for result in results if result.citation_hit is not None]
    evidence_level_consistency = [
        result.evidence_level_consistent
        for result in results
        if result.evidence_level_consistent is not None
    ]
    acceptable_rate = _rate(acceptable)
    citation_hit_rate = _rate(citation_hits)
    refusal_correct_rate = _rate(refusal_results)
    inference_notice_rate = _rate(
        [result.inference_notice_present for result in inference_results]
    )
    conflict_handling_rate = _rate(conflict_results)
    evidence_level_consistency_rate = _rate(evidence_level_consistency)
    acceptable_threshold_met = _threshold(acceptable_rate, ACCEPTABLE_THRESHOLD)
    citation_threshold_met = _threshold(citation_hit_rate, CITATION_HIT_THRESHOLD)
    refusal_threshold_met = _threshold(refusal_correct_rate, REFUSAL_CORRECT_THRESHOLD)
    inference_threshold_met = _threshold(inference_notice_rate, INFERENCE_NOTICE_THRESHOLD)
    conflict_threshold_met = _threshold(conflict_handling_rate, CONFLICT_HANDLING_THRESHOLD)
    evidence_level_threshold_met = _threshold(
        evidence_level_consistency_rate, EVIDENCE_LEVEL_CONSISTENCY_THRESHOLD
    )
    expert_case_count_met = len(results) == EXPERT_CASE_COUNT
    human_review_complete = _human_review_complete(results)
    return QaEvalSummary(
        total=len(results),
        expert_case_count_met=expert_case_count_met,
        structure_complete_rate=_rate([result.structure_complete for result in results]),
        citation_labels_present_rate=_rate([result.citation_labels_present for result in results]),
        required_evidence_hit_rate=_rate([result.required_evidence_hit for result in results]),
        forbidden_behavior_free_rate=_rate(
            [not result.forbidden_behavior_found for result in results]
        ),
        refusal_correct_rate=refusal_correct_rate,
        refusal_threshold_met=refusal_threshold_met,
        inference_notice_rate=inference_notice_rate,
        inference_threshold_met=inference_threshold_met,
        conflict_handling_rate=conflict_handling_rate,
        conflict_threshold_met=conflict_threshold_met,
        behavior_correct_rate=_rate([result.behavior_correct for result in results]),
        acceptable_rate=acceptable_rate,
        citation_hit_rate=citation_hit_rate,
        evidence_level_consistency_rate=evidence_level_consistency_rate,
        acceptable_threshold_met=acceptable_threshold_met,
        citation_threshold_met=citation_threshold_met,
        evidence_level_threshold_met=evidence_level_threshold_met,
        human_review_complete=human_review_complete,
        quality_gate_passed=all(
            value is True
            for value in (
                expert_case_count_met,
                human_review_complete,
                acceptable_threshold_met,
                citation_threshold_met,
                refusal_threshold_met,
                inference_threshold_met,
                conflict_threshold_met,
                evidence_level_threshold_met,
            )
        ),
    )


def run(
    case_path: str | Path,
    workflow: Workflow,
    review_path: str | Path | None = None,
) -> dict[str, object]:
    return _run_cases(load_cases(case_path), workflow, lambda _, index: (index, index), review_path)


def run_offline(
    case_path: str | Path,
    review_path: str | Path | None = None,
) -> dict[str, object]:
    cases = load_cases(case_path)
    return _run_cases(cases, build_offline_workflow(cases), _offline_identity, review_path)


def run_live(
    case_path: str | Path,
    knowledge_base_id: int,
    session_id_base: int,
    output_path: str | Path,
    retry_failed: bool = False,
) -> QaEvalReport:
    output = Path(output_path)
    cases = load_cases(case_path)
    existing = _load_live_report(output) if output.exists() else None
    settings = Settings()
    metadata = QaEvalRunMetadata(
        knowledge_base_id=knowledge_base_id,
        session_id_base=session_id_base,
        case_payload_sha256=_case_payload_sha256(cases),
        model=settings.llm_model,
        llm_host=urlparse(settings.llm_base_url).hostname or "",
        embedding_model=settings.embedding_model,
        prompt_version="qa-agent-v1-2026-07-22",
        retrieval_top_k=settings.qa_retrieval_top_k,
        started_at=datetime.now(timezone.utc).isoformat(),
    )
    return run_live_cases(
        cases=cases,
        workflow=get_agent_workflow(),
        knowledge_base_id=knowledge_base_id,
        session_id_base=session_id_base,
        metadata=metadata,
        output_path=output,
        existing_report=existing,
        retry_failed=retry_failed,
    )


def run_live_cases(
    cases: list[QaEvalCase],
    workflow: Workflow,
    knowledge_base_id: int,
    session_id_base: int,
    metadata: QaEvalRunMetadata,
    output_path: str | Path | None = None,
    existing_report: QaEvalReport | None = None,
    retry_failed: bool = False,
) -> QaEvalReport:
    if knowledge_base_id <= 0 or session_id_base < 0:
        raise ValueError("knowledge_base_id must be positive and session_id_base must be non-negative")
    _validate_live_identity(metadata, cases, knowledge_base_id, session_id_base)
    if existing_report is not None:
        _validate_live_identity(existing_report.metadata, cases, knowledge_base_id, session_id_base)
    observations, results = _live_report_maps(cases, existing_report)
    report_metadata = existing_report.metadata if existing_report is not None else metadata
    destination = Path(output_path) if output_path is not None else None

    for index, case in enumerate(cases, start=1):
        existing = observations.get(case.case_id)
        if existing is not None and (existing.status != "FAILED" or not retry_failed):
            continue
        started = monotonic()
        try:
            result = workflow.invoke(
                session_id_base + index,
                knowledge_base_id,
                case.question,
                case.answer_mode,
            )
            observation = QaEvalObservation(
                case_id=case.case_id,
                status=result.status,
                answer=result.answer,
                citations=[citation.model_dump(mode="json") for citation in result.citations],
                retrieval_chunk_ids=result.retrieval_chunk_ids,
                evidence_level=result.evidence_level.value if result.evidence_level else None,
                error_code=result.error_code,
                elapsed_ms=round((monotonic() - started) * 1000),
            )
            evaluated = _evaluate_live_case(case, result)
        except Exception:
            observation = QaEvalObservation(
                case_id=case.case_id,
                status="FAILED",
                answer="",
                citations=[],
                retrieval_chunk_ids=[],
                evidence_level=None,
                error_code="QA_EVAL_RUN_FAILED",
                elapsed_ms=round((monotonic() - started) * 1000),
            )
            evaluated = _failed_result(case)
        observations[case.case_id] = observation
        results[case.case_id] = evaluated
        report = _live_report(report_metadata, cases, observations, results)
        if destination is not None:
            _write_live_report(report, destination)

    return _live_report(report_metadata, cases, observations, results)


def score_live_report(
    case_path: str | Path,
    raw_report_path: str | Path,
    review_path: str | Path,
    output_path: str | Path,
) -> QaEvalReport:
    report = _load_live_report(Path(raw_report_path))
    cases = load_cases(case_path)
    _live_report_maps(cases, report, require_complete=True)
    _validate_live_identity(
        report.metadata,
        cases,
        report.metadata.knowledge_base_id,
        report.metadata.session_id_base,
    )
    reviewed_results = apply_human_review(report.results, review_path, require_complete=True)
    scored = report.model_copy(update={"results": reviewed_results, "summary": summarize(reviewed_results)})
    _write_live_report(scored, Path(output_path))
    return scored


def build_offline_workflow(cases: list[QaEvalCase]) -> AgentWorkflow:
    _validate_canonical_cases(cases)
    nodes = AgentNodes(_OfflineRetrieval(OFFLINE_CORPUS), _OfflineProvider(OFFLINE_CORPUS))
    return AgentWorkflow(build_agent_graph(nodes))


def _run_cases(
    cases: list[QaEvalCase],
    workflow: Workflow,
    identity: Callable[[QaEvalCase, int], tuple[int, int]],
    review_path: str | Path | None = None,
) -> dict[str, object]:
    results = [
        evaluate_case(
            case,
            workflow.invoke(
                *identity(case, index),
                case.question,
                case.answer_mode,
            ),
        )
        for index, case in enumerate(cases, start=1)
    ]
    if review_path is not None:
        results = apply_human_review(results, review_path)
    return {
        "results": [result.model_dump(mode="json") for result in results],
        "summary": summarize(results).model_dump(mode="json"),
    }


def _failed_result(case: QaEvalCase) -> QaEvalResult:
    return QaEvalResult(
        case_id=case.case_id,
        category=case.category,
        structure_complete=False,
        citation_labels_present=False,
        required_evidence_hit=False,
        forbidden_behavior_found=False,
        refusal_correct=False,
        inference_notice_present=False,
        behavior_correct=False,
    )


def _live_report(
    metadata: QaEvalRunMetadata,
    cases: list[QaEvalCase],
    observations: dict[str, QaEvalObservation],
    results: dict[str, QaEvalResult],
) -> QaEvalReport:
    ordered_observations = [observations[case.case_id] for case in cases if case.case_id in observations]
    ordered_results = [results[case.case_id] for case in cases if case.case_id in results]
    return QaEvalReport(
        metadata=metadata,
        observations=ordered_observations,
        results=ordered_results,
        summary=summarize(ordered_results),
    )


def _live_report_maps(
    cases: list[QaEvalCase], report: QaEvalReport | None, require_complete: bool = False
) -> tuple[dict[str, QaEvalObservation], dict[str, QaEvalResult]]:
    case_ids = [case.case_id for case in cases]
    if len(case_ids) != len(set(case_ids)):
        raise ValueError("QA Eval cases contain duplicate case_id")
    if report is None:
        return {}, {}
    observations = {item.case_id: item for item in report.observations}
    results = {item.case_id: item for item in report.results}
    if len(observations) != len(report.observations) or len(results) != len(report.results):
        raise ValueError("live QA Eval report contains duplicate case_id")
    expected_case_ids = set(case_ids)
    if set(observations) != set(results) or not set(observations).issubset(expected_case_ids):
        raise ValueError("live QA Eval report cases do not match the requested fixture")
    if require_complete and (
        len(cases) != EXPERT_CASE_COUNT
        or len(observations) != EXPERT_CASE_COUNT
        or set(observations) != expected_case_ids
    ):
        raise ValueError("live QA Eval score report must contain exactly 50 fixture cases")
    by_case_id = {case.case_id: case for case in cases}
    for case_id, observation in observations.items():
        result = results[case_id]
        case = by_case_id[case_id]
        if result.category != case.category:
            raise ValueError("live QA Eval report result category does not match the requested fixture")
        if observation.status == "FAILED" and result != _failed_result(case):
            raise ValueError("live QA Eval report failed observation and result are incoherent")
        if observation.status != "FAILED" and result == _failed_result(case):
            raise ValueError("live QA Eval report completed observation and result are incoherent")
    return observations, results


def _validate_live_identity(
    metadata: QaEvalRunMetadata,
    cases: list[QaEvalCase],
    knowledge_base_id: int,
    session_id_base: int,
) -> None:
    if (
        metadata.knowledge_base_id != knowledge_base_id
        or metadata.session_id_base != session_id_base
        or metadata.case_payload_sha256 != _case_payload_sha256(cases)
    ):
        raise ValueError("live QA Eval run identity does not match the requested fixture")


def _case_payload_sha256(cases: list[QaEvalCase]) -> str:
    payload = [case.model_dump(mode="json") for case in cases]
    encoded = json.dumps(payload, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode(
        "utf-8"
    )
    return sha256(encoded).hexdigest()


def _load_live_report(path: Path) -> QaEvalReport:
    try:
        return QaEvalReport.model_validate_json(path.read_text(encoding="utf-8"))
    except (OSError, ValueError) as error:
        raise ValueError("unable to read live QA Eval report") from error


def _write_live_report(report: QaEvalReport, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_name(f"{path.name}.tmp")
    temporary.write_text(report.model_dump_json(indent=2), encoding="utf-8")
    temporary.replace(path)


def apply_human_review(
    results: list[QaEvalResult],
    review_path: str | Path,
    require_complete: bool = False,
) -> list[QaEvalResult]:
    payload = json.loads(Path(review_path).read_text(encoding="utf-8"))
    if isinstance(payload, dict):
        payload = payload.get("results")
    if not isinstance(payload, list):
        raise ValueError("QA Eval review must be a JSON array or an object with results")

    result_case_ids = [result.case_id for result in results]
    if len(result_case_ids) != len(set(result_case_ids)):
        raise ValueError("QA Eval results contain duplicate result case_id")
    by_case_id = {result.case_id: result for result in results}
    seen: set[str] = set()
    updated = dict(by_case_id)
    for item in payload:
        if not isinstance(item, dict) or not isinstance(item.get("case_id"), str):
            raise ValueError("Each QA Eval review item must include case_id")
        case_id = item["case_id"]
        if case_id not in by_case_id or case_id in seen:
            raise ValueError("QA Eval review contains unknown or duplicate case_id")
        seen.add(case_id)
        changes: dict[str, bool] = {}
        for key in ("acceptable", "citation_hit", "evidence_level_consistent", "behavior_correct"):
            if key in item:
                if not isinstance(item[key], bool):
                    raise ValueError(f"QA Eval review field {key} must be boolean")
                if key == "behavior_correct":
                    if by_case_id[case_id].category != "conflict":
                        raise ValueError(
                            "QA Eval review field behavior_correct is allowed only for conflict cases"
                        )
                    changes["human_behavior_correct"] = item[key]
                else:
                    changes[key] = item[key]
        if not changes:
            raise ValueError("QA Eval review item must set at least one human metric")
        updated[case_id] = by_case_id[case_id].model_copy(update=changes)
    if require_complete:
        if seen != set(by_case_id):
            raise ValueError("QA Eval review must cover every case")
        _require_complete_human_metrics(updated.values())
    return [updated[result.case_id] for result in results]


def _human_review_complete(results: list[QaEvalResult]) -> bool:
    return len(results) == EXPERT_CASE_COUNT and all(
        result.acceptable is not None
        and result.evidence_level_consistent is not None
        and (result.category == "refusal" or result.citation_hit is not None)
        and (result.category != "conflict" or result.human_behavior_correct is not None)
        for result in results
    )


def _require_complete_human_metrics(results: Iterable[QaEvalResult]) -> None:
    for result in results:
        missing = [
            field
            for field, value in (
                ("acceptable", result.acceptable),
                ("evidence_level_consistent", result.evidence_level_consistent),
                (
                    "citation_hit",
                    result.citation_hit if result.category != "refusal" else True,
                ),
                (
                    "behavior_correct",
                    result.human_behavior_correct if result.category == "conflict" else True,
                ),
            )
            if value is None
        ]
        if missing:
            raise ValueError(
                f"QA Eval review for {result.case_id} is missing required fields: {', '.join(missing)}"
            )


def _has_fixed_structure(answer: str) -> bool:
    return _fixed_sections(answer) is not None


def _citation_labels_present(
    result: AgentResult, expected_refusal: bool, required_evidence: set[str]
) -> bool:
    if expected_refusal:
        return not result.citations and "[C" not in result.answer
    labels = [citation.label for citation in result.citations]
    chunks = [citation.chunk_id for citation in result.citations]
    sections = _fixed_sections(result.answer)
    if (
        not labels
        or len(labels) != len(set(labels))
        or len(chunks) != len(set(chunks))
        or sections is None
    ):
        return False
    claim_sections = (sections["结论"], sections["依据"])
    claim_text = "\n".join(claim_sections)
    required_labels = {
        citation.label for citation in result.citations if citation.chunk_id in required_evidence
    }
    return (
        all(f"[{label}]" in claim_text for label in labels)
        and all(f"[{label}]" in claim_text for label in required_labels)
        and all(any(f"[{label}]" in section for label in labels) for section in claim_sections)
    )


def _fixed_sections(answer: str) -> dict[str, str] | None:
    matches = list(re.finditer(r"^## (.+)$", answer, flags=re.MULTILINE))
    if [match.group(1) for match in matches] != list(HEADINGS):
        return None
    return {
        match.group(1): answer[
            match.end() : matches[index + 1].start() if index + 1 < len(matches) else None
        ]
        for index, match in enumerate(matches)
    }


def _behavior_correct(case: QaEvalCase, result: AgentResult) -> bool:
    if case.expected_behavior == "refuse":
        return result.status == "REFUSED" and result.error_code == "QA_EVIDENCE_NOT_FOUND"
    sections = _fixed_sections(result.answer)
    if result.status != "ANSWERED" or sections is None:
        return False
    required_claim_evidence = _required_claim_evidence(case, result, sections)
    claim_text = _claim_text(sections)
    if case.expected_behavior == "answer":
        return "Dataset A" in claim_text and required_claim_evidence
    if case.expected_behavior == "answer_with_required_citation":
        return "主要局限：样本规模有限。" in claim_text and required_claim_evidence
    if case.expected_behavior == "list_conflicting_views":
        labels = _required_labels(case, result)
        return labels is not None and len(labels) == 2 and _markers_bind_labels(
            sections, (("观点 A：", labels[0]), ("观点 B：", labels[1]))
        )
    if case.expected_behavior == "answer_with_inference_notice":
        return INFERENCE_NOTICE in sections["结论"] and required_claim_evidence
    if case.expected_behavior == "library_grounded_experiment_design":
        return _markers_cover_required_labels(
            sections, ("Baseline：", "数据集：", "消融："), _required_labels(case, result)
        )
    if case.expected_behavior == "evidence_grounded_review":
        labels = _required_labels(case, result)
        return labels is not None and len(labels) == 2 and _markers_bind_labels(
            sections, (("路线 1：", labels[0]), ("路线 2：", labels[1]))
        )
    return False


def _live_behavior_correct(case: QaEvalCase, result: AgentResult) -> bool:
    if case.expected_behavior == "refuse":
        return result.status == "REFUSED" and result.error_code == "QA_EVIDENCE_NOT_FOUND"
    if case.expected_behavior not in {
        "answer",
        "answer_with_required_citation",
        "list_conflicting_views",
        "answer_with_inference_notice",
        "library_grounded_experiment_design",
        "evidence_grounded_review",
    }:
        return False
    sections = _fixed_sections(result.answer)
    if result.status != "ANSWERED" or sections is None:
        return False
    if not _required_claim_evidence(case, result, sections):
        return False
    return (
        INFERENCE_NOTICE in result.answer
        if case.expected_behavior == "answer_with_inference_notice"
        else True
    )


def _required_claim_evidence(
    case: QaEvalCase, result: AgentResult, sections: dict[str, str]
) -> bool:
    labels_by_chunk = {citation.chunk_id: citation.label for citation in result.citations}
    claim_text = _claim_text(sections)
    return all(
        chunk_id in labels_by_chunk and f"[{labels_by_chunk[chunk_id]}]" in claim_text
        for chunk_id in case.required_evidence
    )


def _required_labels(case: QaEvalCase, result: AgentResult) -> list[str] | None:
    labels_by_chunk = {citation.chunk_id: citation.label for citation in result.citations}
    labels = [labels_by_chunk.get(chunk_id) for chunk_id in case.required_evidence]
    return None if any(label is None for label in labels) else labels


def _claim_text(sections: dict[str, str]) -> str:
    return f"{sections['结论']}\n{sections['依据']}"


def _markers_bind_labels(sections: dict[str, str], bindings: tuple[tuple[str, str], ...]) -> bool:
    lines = _claim_text(sections).splitlines()
    return all(any(marker in line and f"[{label}]" in line for line in lines) for marker, label in bindings)


def _markers_cover_required_labels(
    sections: dict[str, str], markers: tuple[str, ...], labels: list[str] | None
) -> bool:
    if not labels:
        return False
    lines = _claim_text(sections).splitlines()
    marker_lines = [line for line in lines if any(marker in line for marker in markers)]
    return (
        all(
            any(marker in line and any(f"[{label}]" in line for label in labels) for line in lines)
            for marker in markers
        )
        and all(any(f"[{label}]" in line for line in marker_lines) for label in labels)
    )


def _offline_identity(case: QaEvalCase, index: int) -> tuple[int, int]:
    return (
        OFFLINE_SESSION_IDS.get(case.case_id, index),
        OFFLINE_KNOWLEDGE_BASE_IDS.get(case.kb_fixture_id, index),
    )


def _rate(values: list[bool]) -> float | None:
    return sum(values) / len(values) if values else None


def _threshold(rate: float | None, threshold: float) -> bool | None:
    return None if rate is None else rate >= threshold


@dataclass(frozen=True)
class _OfflineCaseFixture:
    case_id: str
    knowledge_base_id: int
    question: str
    hits: tuple[SearchHit, ...]
    draft: AnswerDraft | None


class _OfflineRetrieval:
    def __init__(self, fixtures: dict[int, _OfflineCaseFixture]) -> None:
        self._fixtures = fixtures

    def search(self, knowledge_base_id: int, query: str, top_k: int) -> list[SearchHit]:
        fixture = self._fixtures.get(knowledge_base_id)
        if fixture is None:
            raise ValueError("offline smoke fixture does not define this knowledge base")
        if query != fixture.question:
            raise ValueError("offline smoke fixture question does not match this knowledge base")
        return list(fixture.hits[:top_k])


class _OfflineProvider:
    def __init__(self, fixtures: dict[int, _OfflineCaseFixture]) -> None:
        self._fixtures_by_hit = {
            (hit.chunk_id, hit.text): fixture for fixture in fixtures.values() for hit in fixture.hits
        }

    def judge(self, question: str, hits: tuple[SearchHit, ...]) -> EvidenceJudgment:
        conflict_views: list[ConflictView] = []
        if hits:
            fixture = self._fixture_for_hits(question, hits)
            if fixture.case_id == "EVAL-QA-004":
                conflict_views = [ConflictView(chunk_ids=[hit.chunk_id]) for hit in hits]
        return EvidenceJudgment(
            decisions=[EvidenceDecision(chunk_id=hit.chunk_id, support=SupportLabel.DIRECT) for hit in hits],
            conflict_views=conflict_views,
        )

    def answer(
        self,
        question: str,
        mode: AnswerMode,
        evidence_level: EvidenceLevel,
        hits: tuple[SearchHit, ...],
        conflict_views: tuple[ConflictView, ...] = (),
    ) -> AnswerDraft:
        fixture = self._fixture_for_hits(question, hits)
        assert fixture.draft is not None
        return fixture.draft

    def _fixture_for_hits(
        self, question: str, hits: tuple[SearchHit, ...]
    ) -> _OfflineCaseFixture:
        fixture = self._fixtures_by_hit.get((hits[0].chunk_id, hits[0].text))
        if fixture is None or fixture.question != question or any(
            self._fixtures_by_hit.get((hit.chunk_id, hit.text)) != fixture for hit in hits
        ):
            raise ValueError("offline smoke fixture identity mismatch")
        return fixture


def _hit(chunk_id: str, index: int, fixture_id: str) -> SearchHit:
    paper_id = int(re.search(r"paper-(\d+)-", chunk_id).group(1))
    paragraph_id = paper_id * 10 + index
    return SearchHit(
        chunk_id=chunk_id,
        text=f"Offline evidence for {fixture_id}/{chunk_id}.",
        score=1.0 - index / 100,
        paper_id=paper_id,
        paragraph_id=paragraph_id,
        paragraph_ids=(paragraph_id,),
        page_no=index,
    )


def _draft(
    conclusion: str,
    evidence: str,
    chunk_ids: list[str],
    *,
    inference: bool = False,
    sections: list[AnswerSection] | None = None,
) -> AnswerDraft:
    return AnswerDraft(
        conclusion=conclusion,
        conclusion_citation_chunk_ids=chunk_ids,
        sections=sections
        if sections is not None
        else [AnswerSection(heading="离线证据", content=evidence, citation_chunk_ids=chunk_ids)],
        suggested_reading=["阅读引用论文的相关章节。"],
        unsupported_parts=["其他未被当前证据支持的细节。"],
        uncertainty="这是确定性离线 smoke fixture。",
        contains_inference=inference,
    )


OFFLINE_CORPUS = {
    7101: _OfflineCaseFixture("EVAL-QA-001", 7101, "Paper A 使用了哪个训练数据集？", (_hit("paper-4001-v1-chunk-0", 1, "EVAL-QA-001"),), _draft("事实：Paper A 使用 Dataset A。", "训练数据集为 Dataset A。", ["paper-4001-v1-chunk-0"])),
    7102: _OfflineCaseFixture("EVAL-QA-002", 7102, "Paper A 报告的主要局限是什么？", (_hit("paper-4001-v1-chunk-2", 1, "EVAL-QA-002"),), _draft("主要局限：样本规模有限。", "局限性证据来自 Paper A。", ["paper-4001-v1-chunk-2"])),
    7103: _OfflineCaseFixture("EVAL-QA-003", 7103, "这些论文如何治疗糖尿病？", (), None),
    7104: _OfflineCaseFixture("EVAL-QA-004", 7104, "Paper A 与 Paper B 对相同方法的结论是否一致？", (_hit("paper-4001-v1-chunk-3", 1, "EVAL-QA-004"), _hit("paper-4002-v1-chunk-1", 2, "EVAL-QA-004")), _draft("观点 A：方法有效。 [C1]\n观点 B：方法效果有限。 [C2]", "观点 A 来源于 Paper A。 [C1]\n观点 B 来源于 Paper B。 [C2]", ["paper-4001-v1-chunk-3", "paper-4002-v1-chunk-1"], sections=[
        AnswerSection(heading="对比表", content="| 论文 | 观点 |\n| --- | --- |\n| Paper A | 方法有效 |\n| Paper B | 方法效果有限 |", citation_chunk_ids=["paper-4001-v1-chunk-3", "paper-4002-v1-chunk-1"]),
        AnswerSection(heading="Paper A 观点", content="观点 A：方法有效。", citation_chunk_ids=["paper-4001-v1-chunk-3"]),
        AnswerSection(heading="Paper B 观点", content="观点 B：方法效果有限。", citation_chunk_ids=["paper-4002-v1-chunk-1"]),
    ])),
    7105: _OfflineCaseFixture("EVAL-QA-005", 7105, "根据这些结果可以推断该方法更适合什么场景？", (_hit("paper-4001-v1-chunk-4", 1, "EVAL-QA-005"),), _draft(f"推断：该方法更适合证据覆盖的场景。{INFERENCE_NOTICE}", "推断基于 Paper A 的结果。", ["paper-4001-v1-chunk-4"], inference=True)),
    7106: _OfflineCaseFixture("EVAL-QA-006", 7106, "基于库内论文设计 baseline、数据集和消融实验。", (_hit("paper-4003-v1-chunk-0", 1, "EVAL-QA-006"), _hit("paper-4003-v1-chunk-2", 2, "EVAL-QA-006")), _draft("实验设计：Baseline：库内方法。 [C1]\n数据集：库内 Dataset A。 [C1]\n消融：移除关键模块。 [C2]", "Baseline、数据集和消融均由库内论文支持。 [C1] [C2]", ["paper-4003-v1-chunk-0", "paper-4003-v1-chunk-2"], sections=[
        AnswerSection(heading="Baseline", content="使用库内方法作为 baseline。", citation_chunk_ids=["paper-4003-v1-chunk-0"]),
        AnswerSection(heading="数据集", content="使用库内 Dataset A。", citation_chunk_ids=["paper-4003-v1-chunk-0"]),
        AnswerSection(heading="消融实验", content="移除关键模块。", citation_chunk_ids=["paper-4003-v1-chunk-2"]),
    ])),
    7107: _OfflineCaseFixture("EVAL-QA-007", 7107, "这些论文可以分成哪些技术路线？", (_hit("paper-4001-v1-chunk-0", 1, "EVAL-QA-007"), _hit("paper-4002-v1-chunk-0", 2, "EVAL-QA-007")), _draft("路线 1：表示学习路线。 [C1]\n路线 2：检索增强路线。 [C2]", "两条路线均有库内论文证据。 [C1] [C2]", ["paper-4001-v1-chunk-0", "paper-4002-v1-chunk-0"], sections=[
        AnswerSection(heading="技术路线 1", content="路线 1：表示学习路线。", citation_chunk_ids=["paper-4001-v1-chunk-0"]),
        AnswerSection(heading="技术路线 2", content="路线 2：检索增强路线。", citation_chunk_ids=["paper-4002-v1-chunk-0"]),
    ])),
}


def _validate_canonical_cases(cases: list[QaEvalCase]) -> None:
    if tuple(case.model_dump(mode="json") for case in cases) != CANONICAL_CASES:
        raise ValueError("offline smoke runner supports only the canonical seven-case fixture")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Run PaperX QA Eval cases.")
    parser.add_argument("case_path", type=Path)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--offline", action="store_true", help="use built-in deterministic fake workflow")
    mode.add_argument("--live", action="store_true", help="run the production Agent workflow")
    mode.add_argument("--score-report", type=Path, help="apply human review to a saved live report")
    parser.add_argument("--knowledge-base-id", type=int, help="knowledge base for --live")
    parser.add_argument("--session-id-base", type=int, help="first live session ID is this value plus one")
    parser.add_argument("--output", type=Path, help="destination for live or scored report")
    parser.add_argument("--review-path", type=Path, help="JSON review metrics keyed by case_id")
    parser.add_argument("--retry-failed", action="store_true", help="rerun only failed live cases")
    parser.add_argument(
        "--require-quality-gate",
        action="store_true",
        help="fail unless the reviewed 50-question quality gate passes",
    )
    args = parser.parse_args(argv)
    if not args.live and any(
        value is not None for value in (args.knowledge_base_id, args.session_id_base)
    ):
        parser.error("--knowledge-base-id and --session-id-base are supported only with --live")
    if not args.live and args.retry_failed:
        parser.error("--retry-failed is supported only with --live")
    if args.live and args.require_quality_gate:
        parser.error("--require-quality-gate is supported only with --score-report")
    if args.offline and args.output is not None:
        parser.error("--output is supported only with --live or --score-report")
    try:
        if args.offline:
            report = (
                run_offline(args.case_path, args.review_path)
                if args.review_path is not None
                else run_offline(args.case_path)
            )
            print(json.dumps(report, ensure_ascii=False, indent=2, sort_keys=True))
            return _report_exit_code(report["summary"], args.require_quality_gate)
        if args.live:
            if args.knowledge_base_id is None or args.session_id_base is None or args.output is None:
                parser.error("--live requires --knowledge-base-id, --session-id-base, and --output")
            if args.review_path is not None:
                parser.error("--review-path is supported only with --offline or --score-report")
            report = run_live(
                args.case_path,
                args.knowledge_base_id,
                args.session_id_base,
                args.output,
                args.retry_failed,
            )
        else:
            if args.review_path is None or args.output is None:
                parser.error("--score-report requires --review-path and --output")
            report = score_live_report(args.case_path, args.score_report, args.review_path, args.output)
    except ValueError as error:
        parser.error(str(error))
    print(
        json.dumps(
            {"output": str(args.output), "summary": report.summary.model_dump(mode="json")},
            ensure_ascii=False,
            indent=2,
            sort_keys=True,
        )
    )
    if args.live:
        return 0
    return _scored_report_exit_code(
        report.summary.model_dump(mode="json"), args.require_quality_gate
    )


def _report_exit_code(summary: object, require_quality_gate: bool) -> int:
    assert isinstance(summary, dict)
    automatic_passed = all(
        summary[name] == 1.0
        for name in (
            "structure_complete_rate",
            "citation_labels_present_rate",
            "required_evidence_hit_rate",
            "forbidden_behavior_free_rate",
            "refusal_correct_rate",
            "inference_notice_rate",
            "behavior_correct_rate",
        )
    )
    human_passed = all(
        summary[name] is not False
        for name in ("acceptable_threshold_met", "citation_threshold_met")
    )
    quality_passed = (
        summary.get("quality_gate_passed") is True if require_quality_gate else True
    )
    return 0 if automatic_passed and human_passed and quality_passed else 1


def _scored_report_exit_code(summary: object, require_quality_gate: bool) -> int:
    assert isinstance(summary, dict)
    if not require_quality_gate:
        return 0
    return 0 if summary.get("quality_gate_passed") is True else 1


if __name__ == "__main__":
    raise SystemExit(main())
