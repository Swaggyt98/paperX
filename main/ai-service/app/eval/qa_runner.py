import argparse
from dataclasses import dataclass
import json
from pathlib import Path
import re
from typing import Protocol

from app.agent.graph import AgentWorkflow, build_agent_graph
from app.agent.models import (
    AgentResult,
    AnswerDraft,
    AnswerMode,
    AnswerSection,
    EvidenceDecision,
    EvidenceJudgment,
    EvidenceLevel,
    SupportLabel,
)
from app.agent.nodes import AgentNodes
from app.agent.prompts import INFERENCE_NOTICE
from app.embedding.models import SearchHit
from app.eval.qa_models import QaEvalCase, QaEvalResult, QaEvalSummary


HEADINGS = ("结论", "依据", "引用来源", "建议补充阅读", "未找到证据的部分")
ACCEPTABLE_THRESHOLD = 0.80
CITATION_HIT_THRESHOLD = 0.85
CANONICAL_CASES = (
    ("EVAL-QA-001", "factual_qa"),
    ("EVAL-QA-002", "citation"),
    ("EVAL-QA-003", "refusal"),
    ("EVAL-QA-004", "conflict"),
    ("EVAL-QA-005", "inference"),
    ("EVAL-QA-006", "experiment_design"),
    ("EVAL-QA-007", "review"),
)
FixtureKey = tuple[str, str, str]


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
    citation_labels_present = _citation_labels_present(
        result, expected_refusal, set(case.required_evidence)
    )
    return QaEvalResult(
        case_id=case.case_id,
        category=case.category,
        structure_complete=(expected_refusal and result.status == "REFUSED")
        or (not expected_refusal and _has_fixed_structure(result.answer)),
        citation_labels_present=citation_labels_present,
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
    )


def summarize(results: list[QaEvalResult]) -> QaEvalSummary:
    inference_results = [result for result in results if result.category == "inference"]
    acceptable = [result.acceptable for result in results if result.acceptable is not None]
    citation_hits = [result.citation_hit for result in results if result.citation_hit is not None]
    acceptable_rate = _rate(acceptable)
    citation_hit_rate = _rate(citation_hits)
    return QaEvalSummary(
        total=len(results),
        structure_complete_rate=_rate([result.structure_complete for result in results]),
        citation_labels_present_rate=_rate([result.citation_labels_present for result in results]),
        required_evidence_hit_rate=_rate([result.required_evidence_hit for result in results]),
        forbidden_behavior_free_rate=_rate(
            [not result.forbidden_behavior_found for result in results]
        ),
        refusal_correct_rate=_rate([result.refusal_correct for result in results]),
        inference_notice_rate=_rate(
            [result.inference_notice_present for result in inference_results]
        ),
        acceptable_rate=acceptable_rate,
        citation_hit_rate=citation_hit_rate,
        acceptable_threshold_met=_threshold(acceptable_rate, ACCEPTABLE_THRESHOLD),
        citation_threshold_met=_threshold(citation_hit_rate, CITATION_HIT_THRESHOLD),
    )


def run(case_path: str | Path, workflow: Workflow) -> dict[str, object]:
    return _run_cases(load_cases(case_path), workflow)


def run_offline(case_path: str | Path) -> dict[str, object]:
    cases = load_cases(case_path)
    return _run_cases(cases, build_offline_workflow(cases))


def build_offline_workflow(cases: list[QaEvalCase]) -> AgentWorkflow:
    _validate_canonical_cases(cases)
    fixtures = {
        (case.case_id, case.category, case.question): _OfflineCaseFixture.from_case(case)
        for case in cases
    }
    return AgentWorkflow(build_agent_graph(AgentNodes(_OfflineRetrieval(fixtures), _OfflineProvider(fixtures))))


def _run_cases(cases: list[QaEvalCase], workflow: Workflow) -> dict[str, object]:
    results = [
        evaluate_case(
            case,
            workflow.invoke(index, index, case.question, case.answer_mode),
        )
        for index, case in enumerate(cases, start=1)
    ]
    return {
        "results": [result.model_dump(mode="json") for result in results],
        "summary": summarize(results).model_dump(mode="json"),
    }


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
        match.group(1): answer[match.end() : matches[index + 1].start() if index + 1 < len(matches) else None]
        for index, match in enumerate(matches)
    }


def _rate(values: list[bool]) -> float | None:
    return sum(values) / len(values) if values else None


def _threshold(rate: float | None, threshold: float) -> bool | None:
    return None if rate is None else rate >= threshold


@dataclass(frozen=True)
class _OfflineCaseFixture:
    case_id: str
    category: str
    question: str
    hits: tuple[SearchHit, ...]

    @classmethod
    def from_case(cls, case: QaEvalCase) -> "_OfflineCaseFixture":
        return cls(
            case_id=case.case_id,
            category=case.category,
            question=case.question,
            hits=tuple(_hit(chunk_id, index) for index, chunk_id in enumerate(case.required_evidence, 1)),
        )


class _OfflineRetrieval:
    def __init__(self, fixtures: dict[FixtureKey, _OfflineCaseFixture]) -> None:
        self._fixtures = fixtures
        self._keys_by_question = {key[2]: key for key in fixtures}

    def search(self, knowledge_base_id: int, query: str, top_k: int) -> list[SearchHit]:
        if query not in self._keys_by_question:
            raise ValueError("offline smoke fixture does not define this question")
        return list(self._fixtures[self._keys_by_question[query]].hits[:top_k])


class _OfflineProvider:
    def __init__(self, fixtures: dict[FixtureKey, _OfflineCaseFixture]) -> None:
        self._fixtures = fixtures
        self._keys_by_question = {key[2]: key for key in fixtures}

    def judge(self, question: str, hits: tuple[SearchHit, ...]) -> EvidenceJudgment:
        self._fixture(question)
        return EvidenceJudgment(
            decisions=[EvidenceDecision(chunk_id=hit.chunk_id, support=SupportLabel.DIRECT) for hit in hits]
        )

    def answer(
        self,
        question: str,
        mode: AnswerMode,
        evidence_level: EvidenceLevel,
        hits: tuple[SearchHit, ...],
    ) -> AnswerDraft:
        fixture = self._fixture(question)
        citation_ids = [hit.chunk_id for hit in hits]
        conclusion = f"{fixture.case_id} 的离线固定结论。"
        if fixture.category == "inference":
            conclusion = f"{conclusion}{INFERENCE_NOTICE}"
        return AnswerDraft(
            conclusion=conclusion,
            conclusion_citation_chunk_ids=citation_ids,
            sections=[
                AnswerSection(
                    heading="离线证据",
                    content="该结论仅来自当前个人知识库的固定检索证据。",
                    citation_chunk_ids=citation_ids,
                )
            ],
            suggested_reading=["阅读引用论文的相关章节。"],
            unsupported_parts=["其他未被当前证据支持的细节。"],
            uncertainty="这是确定性离线 smoke fixture。",
            contains_inference=fixture.category == "inference",
        )

    def _fixture(self, question: str) -> _OfflineCaseFixture:
        if question not in self._keys_by_question:
            raise ValueError("offline smoke fixture does not define this question")
        return self._fixtures[self._keys_by_question[question]]


def _hit(chunk_id: str, index: int) -> SearchHit:
    paper_id = int(re.search(r"paper-(\d+)-", chunk_id).group(1))
    paragraph_id = paper_id * 10 + index
    return SearchHit(
        chunk_id=chunk_id,
        text=f"Offline evidence for {chunk_id}.",
        score=1.0 - index / 100,
        paper_id=paper_id,
        paragraph_id=paragraph_id,
        paragraph_ids=(paragraph_id,),
        page_no=index,
    )


def _validate_canonical_cases(cases: list[QaEvalCase]) -> None:
    if tuple((case.case_id, case.category) for case in cases) != CANONICAL_CASES:
        raise ValueError("offline smoke runner supports only the canonical seven-case fixture")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Run deterministic PaperX QA Eval smoke cases.")
    parser.add_argument("case_path", type=Path)
    parser.add_argument("--offline", action="store_true", help="use built-in deterministic fake workflow")
    args = parser.parse_args(argv)
    if not args.offline:
        parser.error("an injected workflow is required; use --offline for smoke evaluation")
    try:
        report = run_offline(args.case_path)
    except ValueError as error:
        parser.error(str(error))
    print(json.dumps(report, ensure_ascii=False, indent=2, sort_keys=True))
    summary = report["summary"]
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
        )
    )
    human_passed = all(
        summary[name] is not False
        for name in ("acceptable_threshold_met", "citation_threshold_met")
    )
    return 0 if automatic_passed and human_passed else 1


if __name__ == "__main__":
    raise SystemExit(main())
