import argparse
import json
from pathlib import Path
from typing import Protocol

from app.agent.models import AgentCitation, AgentResult, AnswerMode, EvidenceLevel
from app.agent.prompts import INFERENCE_NOTICE
from app.eval.qa_models import QaEvalCase, QaEvalResult, QaEvalSummary


HEADINGS = ("结论", "依据", "引用来源", "建议补充阅读", "未找到证据的部分")
ACCEPTABLE_THRESHOLD = 0.80
CITATION_HIT_THRESHOLD = 0.85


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
    citation_labels_present = _citation_labels_present(result, expected_refusal)
    return QaEvalResult(
        case_id=case.case_id,
        category=case.category,
        structure_complete=expected_refusal or _has_fixed_structure(result.answer),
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
    results = [
        evaluate_case(
            case,
            workflow.invoke(index, index, case.question, case.answer_mode),
        )
        for index, case in enumerate(load_cases(case_path), start=1)
    ]
    return {
        "results": [result.model_dump(mode="json") for result in results],
        "summary": summarize(results).model_dump(mode="json"),
    }


def _has_fixed_structure(answer: str) -> bool:
    return [line[3:] for line in answer.splitlines() if line.startswith("## ")] == list(HEADINGS)


def _citation_labels_present(result: AgentResult, expected_refusal: bool) -> bool:
    if expected_refusal:
        return not result.citations and "[C" not in result.answer
    return bool(result.citations) and all(
        citation.label and f"[{citation.label}]" in result.answer for citation in result.citations
    )


def _rate(values: list[bool]) -> float | None:
    return sum(values) / len(values) if values else None


def _threshold(rate: float | None, threshold: float) -> bool | None:
    return None if rate is None else rate >= threshold


class _OfflineSmokeWorkflow:
    _CHUNKS = (
        ("paper-4001-v1-chunk-0",),
        ("paper-4001-v1-chunk-2",),
        (),
        ("paper-4001-v1-chunk-3", "paper-4002-v1-chunk-1"),
        ("paper-4001-v1-chunk-4",),
        ("paper-4003-v1-chunk-0", "paper-4003-v1-chunk-2"),
        ("paper-4001-v1-chunk-0", "paper-4002-v1-chunk-0"),
    )

    def invoke(
        self, session_id: int, knowledge_base_id: int, question: str, answer_mode: AnswerMode
    ) -> AgentResult:
        chunk_ids = self._CHUNKS[session_id - 1]
        if not chunk_ids:
            return AgentResult(
                status="REFUSED",
                error_code="QA_EVIDENCE_NOT_FOUND",
                answer="当前个人知识库没有足够证据支持该问题。",
                uncertainty="无法基于当前知识库形成可靠结论。",
            )
        citations = [
            AgentCitation(
                label=f"C{index}",
                chunk_id=chunk_id,
                paper_id=4000 + index,
                paragraph_id=7000 + index,
                page_no=index,
                quote_text="Offline smoke evidence.",
                support_claim="Offline smoke claim.",
            )
            for index, chunk_id in enumerate(chunk_ids, start=1)
        ]
        labels = " ".join(f"[{citation.label}]" for citation in citations)
        answer = "\n\n".join(
            (
                f"## 结论\n离线 smoke 回答。 {labels}",
                f"## 依据\n来自当前个人知识库的固定证据。 {labels}",
                f"## 引用来源\n" + "\n".join(f"- [{item.label}]" for item in citations),
                "## 建议补充阅读\n- 阅读引用论文的相关章节。",
                "## 未找到证据的部分\n- 其他未被当前证据支持的细节。",
            )
        )
        if session_id == 5:
            answer = f"{answer}\n\n{INFERENCE_NOTICE}"
        return AgentResult(
            status="ANSWERED",
            answer=answer,
            citations=citations,
            evidence_level=EvidenceLevel.LOW,
            uncertainty="这是确定性离线 smoke fixture。",
        )


def main() -> int:
    parser = argparse.ArgumentParser(description="Run deterministic PaperX QA Eval smoke cases.")
    parser.add_argument("case_path", type=Path)
    parser.add_argument("--offline", action="store_true", help="use built-in deterministic fake workflow")
    args = parser.parse_args()
    if not args.offline:
        parser.error("an injected workflow is required; use --offline for smoke evaluation")
    report = run(args.case_path, _OfflineSmokeWorkflow())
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
