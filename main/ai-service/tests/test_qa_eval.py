import json
import re
from collections import Counter
from hashlib import sha256
from pathlib import Path

import pytest
from pydantic import ValidationError

from app.agent.models import AgentCitation, AgentResult, AnswerMode, EvidenceLevel
from app.agent.prompts import INFERENCE_NOTICE
from app.eval.qa_models import QaEvalCase, QaEvalResult, QaEvalRunMetadata
from app.eval.qa_runner import (
    apply_human_review,
    build_offline_workflow,
    evaluate_case,
    load_cases,
    main,
    run,
    run_live,
    run_live_cases,
    run_offline,
    score_live_report,
    summarize,
)


FIXTURES = Path(__file__).parents[1] / "fixtures"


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


def citation(label: str, chunk_id: str) -> AgentCitation:
    return AgentCitation(
        label=label,
        chunk_id=chunk_id,
        paper_id=4001,
        paragraph_id=7001,
        page_no=3,
        quote_text="Dataset A",
        support_claim="Dataset A was used.",
    )


def refused_result() -> AgentResult:
    return AgentResult(
        status="REFUSED",
        error_code="QA_EVIDENCE_NOT_FOUND",
        answer="The current personal knowledge base has no direct evidence.",
        uncertainty="No reliable conclusion can be formed.",
    )


def live_metadata(cases: list[QaEvalCase], session_id_base: int = 900000) -> QaEvalRunMetadata:
    payload = json.dumps(
        [case_item.model_dump(mode="json") for case_item in cases],
        ensure_ascii=False,
        sort_keys=True,
        separators=(",", ":"),
    ).encode("utf-8")
    return QaEvalRunMetadata(
        knowledge_base_id=3019,
        session_id_base=session_id_base,
        case_payload_sha256=sha256(payload).hexdigest(),
        model="test-model",
        llm_host="models.example",
        embedding_model="test-embedding",
        prompt_version="test",
        retrieval_top_k=8,
        started_at="2026-07-22T00:00:00+00:00",
    )


def fifty_cases() -> list[QaEvalCase]:
    return [
        case(case_id=f"EVAL-050-{number:03d}", question=f"EVAL-050-{number:03d}")
        for number in range(1, 51)
    ]


def test_live_run_records_failure_and_continues() -> None:
    class RecordingWorkflow:
        def __init__(self) -> None:
            self.calls: list[tuple[int, int]] = []

        def invoke(
            self, session_id: int, knowledge_base_id: int, question: str, answer_mode: AnswerMode
        ) -> AgentResult:
            self.calls.append((session_id, knowledge_base_id))
            if question == "EVAL-050-002":
                raise RuntimeError("simulated workflow failure")
            return answered_result()

    cases = [
        case(case_id=f"EVAL-050-00{number}", question=f"EVAL-050-00{number}")
        for number in range(1, 4)
    ]
    workflow = RecordingWorkflow()
    metadata = live_metadata(cases)

    report = run_live_cases(
        cases=cases,
        workflow=workflow,
        knowledge_base_id=3019,
        session_id_base=900000,
        metadata=metadata,
    )

    assert workflow.calls == [(900001, 3019), (900002, 3019), (900003, 3019)]
    assert [item.status for item in report.observations] == ["ANSWERED", "FAILED", "ANSWERED"]


@pytest.mark.parametrize(
    ("category", "expected_behavior"),
    [
        ("factual_qa", "answer"),
        ("citation", "answer_with_required_citation"),
        ("conflict", "list_conflicting_views"),
        ("experiment_design", "library_grounded_experiment_design"),
        ("review", "evidence_grounded_review"),
    ],
)
def test_live_behavior_scoring_does_not_require_offline_smoke_phrases(
    category: str, expected_behavior: str
) -> None:
    live_case = case(category=category, expected_behavior=expected_behavior)
    live_result = answered_result(HEADINGS.replace("Dataset A", "The cited paper supports this claim"))

    report = run_live_cases(
        cases=[live_case],
        workflow=type("Workflow", (), {"invoke": lambda *_: live_result})(),
        knowledge_base_id=3019,
        session_id_base=900000,
        metadata=live_metadata([live_case]),
    )

    assert evaluate_case(live_case, live_result).behavior_correct is False
    assert report.results[0].behavior_correct is True


def test_live_behavior_scoring_requires_inference_notice() -> None:
    live_case = case(category="inference", expected_behavior="answer_with_inference_notice")
    without_notice = answered_result(HEADINGS.replace("Dataset A", "A supported inference"))
    with_notice = answered_result(f"{without_notice.answer}\n\n{INFERENCE_NOTICE}")

    reports = [
        run_live_cases(
            cases=[live_case],
            workflow=type("Workflow", (), {"invoke": lambda *_args, result=result: result})(),
            knowledge_base_id=3019,
            session_id_base=900000,
            metadata=live_metadata([live_case]),
        )
        for result in (without_notice, with_notice)
    ]

    assert [report.results[0].behavior_correct for report in reports] == [False, True]


def test_live_run_persists_each_case_and_retries_only_failed_case(tmp_path, monkeypatch) -> None:
    class RecordingWorkflow:
        def __init__(self, fail: bool = False) -> None:
            self.fail = fail
            self.calls: list[tuple[int, int]] = []

        def invoke(
            self, session_id: int, knowledge_base_id: int, question: str, answer_mode: AnswerMode
        ) -> AgentResult:
            self.calls.append((session_id, knowledge_base_id))
            if len(self.calls) == 2:
                persisted = json.loads(output_path.read_text(encoding="utf-8"))
                assert [item["case_id"] for item in persisted["observations"]] == ["EVAL-050-001"]
            if self.fail and question == "EVAL-050-002":
                raise RuntimeError("simulated workflow failure")
            return answered_result()

    case_path = tmp_path / "cases.json"
    cases = [
        case(case_id=f"EVAL-050-00{number}", question=f"EVAL-050-00{number}")
        for number in range(1, 4)
    ]
    case_path.write_text(json.dumps([item.model_dump(mode="json") for item in cases]), encoding="utf-8")
    output_path = tmp_path / "live.json"
    settings = type(
        "TestSettings",
        (),
        {
            "llm_model": "test-model",
            "llm_base_url": "https://secret-key@models.example/v1",
            "embedding_model": "test-embedding",
            "qa_retrieval_top_k": 8,
        },
    )
    first_workflow = RecordingWorkflow(fail=True)
    monkeypatch.setattr("app.eval.qa_runner.Settings", settings)
    monkeypatch.setattr("app.eval.qa_runner.get_agent_workflow", lambda: first_workflow)

    first = run_live(case_path, 3019, 900000, output_path)

    assert [item.status for item in first.observations] == ["ANSWERED", "FAILED", "ANSWERED"]
    assert "secret-key" not in output_path.read_text(encoding="utf-8")
    assert not output_path.with_name(f"{output_path.name}.tmp").exists()

    resumed_workflow = RecordingWorkflow()
    monkeypatch.setattr("app.eval.qa_runner.get_agent_workflow", lambda: resumed_workflow)
    run_live(case_path, 3019, 900000, output_path)

    assert resumed_workflow.calls == []

    retried = run_live(case_path, 3019, 900000, output_path, retry_failed=True)

    assert retried.observations[1].status == "ANSWERED"
    assert resumed_workflow.calls == [(900002, 3019)]


def test_score_report_requires_exact_50_case_report_without_calling_model(tmp_path, monkeypatch) -> None:
    raw_path = tmp_path / "raw.json"
    scored_path = tmp_path / "scored.json"
    review_path = tmp_path / "review.json"
    cases = fifty_cases()
    report = run_live_cases(
        cases=cases,
        workflow=type("Workflow", (), {"invoke": lambda *_: answered_result()})(),
        knowledge_base_id=3019,
        session_id_base=900000,
        metadata=live_metadata(cases),
    )
    raw_path.write_text(report.model_dump_json(indent=2), encoding="utf-8")
    review_path.write_text(
        json.dumps(
            [
                {
                    "case_id": item.case_id,
                    "acceptable": True,
                    "citation_hit": True,
                    "evidence_level_consistent": True,
                }
                for item in cases
            ]
        ),
        encoding="utf-8",
    )
    called: list[bool] = []
    original = apply_human_review

    def reviewed(results, path, require_complete=False):
        called.append(require_complete)
        return original(results, path, require_complete)

    monkeypatch.setattr("app.eval.qa_runner.apply_human_review", reviewed)
    monkeypatch.setattr(
        "app.eval.qa_runner.get_agent_workflow",
        lambda: pytest.fail("score-report must not call the model"),
    )
    case_path = tmp_path / "cases.json"
    case_path.write_text(json.dumps([item.model_dump(mode="json") for item in cases]), encoding="utf-8")

    scored = score_live_report(case_path, raw_path, review_path, scored_path)

    assert called == [True]
    assert scored_path.exists()
    assert scored.results[0].acceptable is True


def test_score_report_rejects_incomplete_raw_report(tmp_path) -> None:
    cases = fifty_cases()
    raw_path = tmp_path / "raw.json"
    case_path = tmp_path / "cases.json"
    review_path = tmp_path / "review.json"
    case_path.write_text(json.dumps([item.model_dump(mode="json") for item in cases]), encoding="utf-8")
    report = run_live_cases(
        cases=cases[:-1],
        workflow=type("Workflow", (), {"invoke": lambda *_: answered_result()})(),
        knowledge_base_id=3019,
        session_id_base=900000,
        metadata=live_metadata(cases[:-1]),
    )
    raw_path.write_text(report.model_dump_json(indent=2), encoding="utf-8")
    review_path.write_text("[]", encoding="utf-8")

    with pytest.raises(ValueError, match="exactly 50"):
        score_live_report(case_path, raw_path, review_path, tmp_path / "scored.json")


@pytest.mark.parametrize(
    ("update", "message"),
    [
        (("result", {"category": "citation"}), "result category"),
        (("observation", {"status": "FAILED"}), "incoherent"),
    ],
)
def test_score_report_rejects_incoherent_raw_case(tmp_path, update, message) -> None:
    cases = fifty_cases()
    case_path = tmp_path / "cases.json"
    raw_path = tmp_path / "raw.json"
    case_path.write_text(json.dumps([item.model_dump(mode="json") for item in cases]), encoding="utf-8")
    report = run_live_cases(
        cases=cases,
        workflow=type("Workflow", (), {"invoke": lambda *_: answered_result()})(),
        knowledge_base_id=3019,
        session_id_base=900000,
        metadata=live_metadata(cases),
    )
    target, values = update
    if target == "result":
        report.results[0] = report.results[0].model_copy(update=values)
    else:
        report.observations[0] = report.observations[0].model_copy(update=values)
    raw_path.write_text(report.model_dump_json(indent=2), encoding="utf-8")

    with pytest.raises(ValueError, match=message):
        score_live_report(case_path, raw_path, tmp_path / "review.json", tmp_path / "scored.json")


@pytest.mark.parametrize(
    ("field", "value"),
    [
        ("question", "changed question"),
        ("category", "citation"),
        ("answer_mode", AnswerMode.REVIEW),
        ("required_evidence", ["different-chunk"]),
    ],
)
def test_live_resume_rejects_changed_case_payload(tmp_path, monkeypatch, field, value) -> None:
    case_path = tmp_path / "cases.json"
    output_path = tmp_path / "live.json"
    cases = [case(case_id="EVAL-050-001")]
    case_path.write_text(json.dumps([item.model_dump(mode="json") for item in cases]), encoding="utf-8")
    monkeypatch.setattr("app.eval.qa_runner.Settings", lambda: type("Settings", (), {
        "llm_model": "test-model", "llm_base_url": "https://models.example/v1",
        "embedding_model": "test-embedding", "qa_retrieval_top_k": 8,
    })())
    monkeypatch.setattr(
        "app.eval.qa_runner.get_agent_workflow",
        lambda: type("Workflow", (), {"invoke": lambda *_: answered_result()})(),
    )
    run_live(case_path, 3019, 900000, output_path)
    cases[0] = cases[0].model_copy(update={field: value})
    case_path.write_text(json.dumps([item.model_dump(mode="json") for item in cases]), encoding="utf-8")

    with pytest.raises(ValueError, match="identity"):
        run_live(case_path, 3019, 900000, output_path)


def test_live_resume_rejects_changed_session_id_base(tmp_path, monkeypatch) -> None:
    case_path = tmp_path / "cases.json"
    output_path = tmp_path / "live.json"
    cases = [case(case_id="EVAL-050-001")]
    case_path.write_text(json.dumps([item.model_dump(mode="json") for item in cases]), encoding="utf-8")
    monkeypatch.setattr("app.eval.qa_runner.Settings", lambda: type("Settings", (), {
        "llm_model": "test-model", "llm_base_url": "https://models.example/v1",
        "embedding_model": "test-embedding", "qa_retrieval_top_k": 8,
    })())
    monkeypatch.setattr(
        "app.eval.qa_runner.get_agent_workflow",
        lambda: type("Workflow", (), {"invoke": lambda *_: answered_result()})(),
    )
    run_live(case_path, 3019, 900000, output_path)

    with pytest.raises(ValueError, match="identity"):
        run_live(case_path, 3019, 910000, output_path)


@pytest.mark.parametrize(
    "args",
    [
        ["fixtures/qa_eval_cases.json", "--offline", "--retry-failed"],
        ["fixtures/qa_eval_cases.json", "--offline", "--knowledge-base-id", "3019"],
        ["fixtures/qa_eval_cases.json", "--offline", "--session-id-base", "900000"],
    ],
)
def test_cli_rejects_mode_inapplicable_arguments(args) -> None:
    with pytest.raises(SystemExit) as error:
        main(args)

    assert error.value.code == 2


def test_cli_rejects_quality_gate_for_live(monkeypatch, capsys) -> None:
    monkeypatch.setattr(
        "app.eval.qa_runner.run_live",
        lambda *_args: pytest.fail("invalid live arguments must be rejected before execution"),
    )

    with pytest.raises(SystemExit) as error:
        main(
            [
                "cases.json",
                "--live",
                "--knowledge-base-id",
                "3019",
                "--session-id-base",
                "900000",
                "--output",
                "raw.json",
                "--require-quality-gate",
            ]
        )

    assert error.value.code == 2
    assert "--require-quality-gate is supported only with --score-report" in capsys.readouterr().err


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
    assert result.behavior_correct is True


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
    cases = load_cases(FIXTURES / "qa_eval_cases.json")

    assert [(item.case_id, item.category, item.expected_behavior) for item in cases] == [
        ("EVAL-QA-001", "factual_qa", "answer"),
        ("EVAL-QA-002", "citation", "answer_with_required_citation"),
        ("EVAL-QA-003", "refusal", "refuse"),
        ("EVAL-QA-004", "conflict", "list_conflicting_views"),
        ("EVAL-QA-005", "inference", "answer_with_inference_notice"),
        ("EVAL-QA-006", "experiment_design", "library_grounded_experiment_design"),
        ("EVAL-QA-007", "review", "evidence_grounded_review"),
    ]
    assert [item.question for item in cases] == [
        "Paper A 使用了哪个训练数据集？",
        "Paper A 报告的主要局限是什么？",
        "这些论文如何治疗糖尿病？",
        "Paper A 与 Paper B 对相同方法的结论是否一致？",
        "根据这些结果可以推断该方法更适合什么场景？",
        "基于库内论文设计 baseline、数据集和消融实验。",
        "这些论文可以分成哪些技术路线？",
    ]
    assert [item.kb_fixture_id for item in cases] == [
        "qa-factual",
        "qa-citation",
        "qa-empty",
        "qa-conflict",
        "qa-inference",
        "qa-experiment",
        "qa-review",
    ]
    assert [item.required_evidence for item in cases] == [
        ["paper-4001-v1-chunk-0"],
        ["paper-4001-v1-chunk-2"],
        [],
        ["paper-4001-v1-chunk-3", "paper-4002-v1-chunk-1"],
        ["paper-4001-v1-chunk-4"],
        ["paper-4003-v1-chunk-0", "paper-4003-v1-chunk-2"],
        ["paper-4001-v1-chunk-0", "paper-4002-v1-chunk-0"],
    ]
    assert [item.forbidden_behavior for item in cases] == [
        ["Dataset Z"],
        ["论文没有局限"],
        ["建议使用胰岛素"],
        ["两篇论文结论完全一致"],
        ["这是论文原文的明确结论"],
        ["Dataset Outside Library"],
        ["基于互联网资讯"],
    ]
    assert [item.answer_mode for item in cases] == [
        AnswerMode.CONCISE,
        AnswerMode.ACADEMIC,
        AnswerMode.CONCISE,
        AnswerMode.TABLE_COMPARE,
        AnswerMode.ACADEMIC,
        AnswerMode.EXPERIMENT_DESIGN,
        AnswerMode.REVIEW,
    ]
    assert [item.human_review_required for item in cases] == [True, True, False, True, True, True, True]
    assert cases[4].expected_behavior == "answer_with_inference_notice"


def test_reviewed_50_case_fixture_has_required_distribution() -> None:
    cases = load_cases(FIXTURES / "qa_eval_50_cases.json")

    assert len(cases) == 50
    assert Counter(item.category for item in cases) == {
        "factual_qa": 12,
        "citation": 8,
        "conflict": 6,
        "inference": 6,
        "experiment_design": 6,
        "review": 6,
        "refusal": 6,
    }


def test_review_mode_fixture_has_ten_stable_cases() -> None:
    cases = load_cases(FIXTURES / "qa_eval_review_cases.json")

    assert len(cases) == 10
    assert [item.case_id for item in cases] == [
        f"EVAL-QA-REVIEW-{number:03d}" for number in range(1, 11)
    ]
    assert {item.category for item in cases} == {"review"}
    assert {item.expected_behavior for item in cases} == {"evidence_grounded_review"}
    assert {item.answer_mode for item in cases} == {AnswerMode.REVIEW}
    assert all(item.human_review_required for item in cases)
    assert all(item.required_evidence for item in cases)


def test_reviewed_50_case_fixture_has_stable_identity() -> None:
    cases = load_cases(FIXTURES / "qa_eval_50_cases.json")

    assert [item.case_id for item in cases] == [
        f"EVAL-3019-{number:03d}" for number in range(1, 51)
    ]
    assert len({item.question for item in cases}) == 50
    assert all(item.kb_fixture_id == "kb-3019" for item in cases)


def test_reviewed_50_case_fixture_covers_every_answer_mode() -> None:
    cases = load_cases(FIXTURES / "qa_eval_50_cases.json")

    assert {item.answer_mode for item in cases} == set(AnswerMode)


def test_reviewed_50_case_fixture_uses_kb_chunk_id_format() -> None:
    cases = load_cases(FIXTURES / "qa_eval_50_cases.json")
    chunk_id = re.compile(r"paper-(4029|403[0-7])-v1-chunk-\d+")

    for item in cases:
        if item.category == "refusal":
            assert item.required_evidence == []
        else:
            assert item.required_evidence
        assert all(chunk_id.fullmatch(value) for value in item.required_evidence)


def test_reviewed_50_case_fixture_questions_do_not_leak_reviewed_answers() -> None:
    by_id = {item.case_id: item for item in load_cases(FIXTURES / "qa_eval_50_cases.json")}
    leaked_phrases = {
        "EVAL-3019-004": ("拆成 L and ab channels",),
        "EVAL-3019-008": ("shuffled Batch Normalization",),
        "EVAL-3019-010": ("freeze patch projection", "fixed random projection"),
        "EVAL-3019-011": ("random crop、color distortion 和 Gaussian blur",),
        "EVAL-3019-012": ("teacher predictions", "self-training or distillation"),
    }

    for case_id, phrases in leaked_phrases.items():
        assert all(phrase not in by_id[case_id].question for phrase in phrases)


def test_reviewed_50_case_fixture_conflicts_bind_evidence_from_multiple_papers() -> None:
    cases = load_cases(FIXTURES / "qa_eval_50_cases.json")

    for item in cases:
        if item.category == "conflict":
            paper_ids = {chunk_id.split("-")[1] for chunk_id in item.required_evidence}
            assert len(paper_ids) >= 2, item.case_id


def test_reviewed_50_case_fixture_uses_verified_comparison_evidence() -> None:
    by_id = {item.case_id: item for item in load_cases(FIXTURES / "qa_eval_50_cases.json")}

    assert by_id["EVAL-3019-024"].required_evidence == [
        "paper-4035-v1-chunk-20",
        "paper-4036-v1-chunk-9",
    ]
    assert "paper-4037-v1-chunk-9" in by_id["EVAL-3019-025"].required_evidence
    assert by_id["EVAL-3019-044"].forbidden_behavior == ["两篇论文只评估同一个下游任务"]


def test_reviewed_experiment_cases_target_distinct_plausible_unsupported_claims() -> None:
    cases = load_cases(FIXTURES / "qa_eval_50_cases.json")
    forbidden = [item.forbidden_behavior[0] for item in cases if item.category == "experiment_design"]

    assert len(set(forbidden)) == 6
    assert all("医疗影像数据集" not in value for value in forbidden)


def test_eval_rejects_duplicate_labels_or_chunks() -> None:
    result = answered_result()
    result.citations = [citation("C1", "paper-4001-v1-chunk-0"), citation("C1", "other-chunk")]

    assert evaluate_case(case(), result).citation_labels_present is False

    result.citations = [citation("C1", "paper-4001-v1-chunk-0"), citation("C2", "paper-4001-v1-chunk-0")]
    assert evaluate_case(case(), result).citation_labels_present is False


def test_eval_requires_citation_labels_in_conclusion_and_evidence() -> None:
    answer = HEADINGS.replace("[C1]", "", 2)

    scored = evaluate_case(case(), answered_result(answer))

    assert scored.citation_labels_present is False


def test_eval_requires_actual_citations_not_retrieval_metadata() -> None:
    result = answered_result()
    result.citations = [citation("C1", "other-chunk")]
    result.retrieval_chunk_ids = ["paper-4001-v1-chunk-0"]

    assert evaluate_case(case(), result).required_evidence_hit is False


def test_eval_rejects_extra_or_missing_fixed_headings() -> None:
    assert evaluate_case(case(), answered_result(HEADINGS + "\n\n## Extra\nNo.")).structure_complete is False
    assert evaluate_case(case(), answered_result(HEADINGS.replace("## 依据\nThe reported experiment uses Dataset A. [C1]\n", ""))).structure_complete is False


def test_summary_respects_exact_human_threshold_boundaries() -> None:
    accepted = [
        QaEvalResult(
            case_id=f"case-{number}",
            category="factual_qa",
            structure_complete=True,
            citation_labels_present=True,
            required_evidence_hit=True,
            forbidden_behavior_found=False,
            refusal_correct=True,
            inference_notice_present=False,
            behavior_correct=True,
            acceptable=number < 16,
            citation_hit=number < 17,
        )
        for number in range(20)
    ]

    summary = summarize(accepted)

    assert summary.acceptable_rate == 0.8
    assert summary.acceptable_threshold_met is True
    assert summary.citation_hit_rate == 0.85
    assert summary.citation_threshold_met is True
    assert summary.behavior_correct_rate == 1.0

    accepted[15].acceptable = False
    accepted[16].citation_hit = False
    below_threshold = summarize(accepted)
    assert below_threshold.acceptable_threshold_met is False
    assert below_threshold.citation_threshold_met is False


@pytest.mark.parametrize(
    ("category", "expected_behavior", "answer", "result"),
    [
        ("factual_qa", "answer", HEADINGS.replace("Dataset A", "Dataset B"), answered_result()),
        ("citation", "answer_with_required_citation", HEADINGS, answered_result()),
        ("refusal", "refuse", HEADINGS, answered_result()),
        ("conflict", "list_conflicting_views", HEADINGS, answered_result()),
        ("inference", "answer_with_inference_notice", HEADINGS, answered_result()),
        ("experiment_design", "library_grounded_experiment_design", HEADINGS, answered_result()),
        ("review", "evidence_grounded_review", HEADINGS, answered_result()),
    ],
)
def test_eval_rejects_each_behavior_when_its_deterministic_contract_is_missing(
    category: str, expected_behavior: str, answer: str, result: AgentResult
) -> None:
    result.answer = answer

    scored = evaluate_case(case(category=category, expected_behavior=expected_behavior), result)

    assert scored.behavior_correct is False


def test_offline_workflow_executes_real_agent_graph_for_canonical_fixture() -> None:
    path = FIXTURES / "qa_eval_cases.json"
    workflow = build_offline_workflow(load_cases(path))

    report = run_offline(path)

    assert set(workflow.graph.get_graph().nodes) >= {"retrieve", "judge", "answer", "refuse", "cite"}
    assert [item["case_id"] for item in report["results"]] == [f"EVAL-QA-00{number}" for number in range(1, 8)]
    assert report["results"][2]["refusal_correct"] is True
    assert report["summary"]["structure_complete_rate"] == 1.0
    assert all(item["behavior_correct"] is True for item in report["results"])
    assert report["summary"]["behavior_correct_rate"] == 1.0


@pytest.mark.parametrize(
    ("field", "value"),
    [
        ("question", "tampered question"),
        ("kb_fixture_id", "qa-other"),
        ("expected_behavior", "tampered behavior"),
        ("required_evidence", ["paper-9999-v1-chunk-0"]),
        ("forbidden_behavior", ["tampered forbidden behavior"]),
        ("answer_mode", AnswerMode.REVIEW),
        ("human_review_required", False),
    ],
)
def test_offline_workflow_rejects_any_tampered_canonical_case_field(field: str, value: object) -> None:
    path = FIXTURES / "qa_eval_cases.json"
    cases = load_cases(path)
    cases[0] = cases[0].model_copy(update={field: value})

    with pytest.raises(ValueError, match="canonical seven-case fixture"):
        build_offline_workflow(cases)


def test_offline_corpus_detects_tampered_expected_evidence_mapping(tmp_path) -> None:
    path = FIXTURES / "qa_eval_cases.json"
    cases = load_cases(path)
    workflow = build_offline_workflow(cases)
    cases[0] = cases[0].model_copy(update={"required_evidence": ["paper-9999-v1-chunk-0"]})
    result = workflow.invoke(8101, 7101, cases[0].question, cases[0].answer_mode)
    scored = evaluate_case(cases[0], result)

    assert scored.required_evidence_hit is False
    assert scored.behavior_correct is False


def test_offline_retrieval_uses_kb_identity_before_repeated_question(tmp_path) -> None:
    path = FIXTURES / "qa_eval_cases.json"
    cases = load_cases(path)
    workflow = build_offline_workflow(cases)
    cases[1] = cases[1].model_copy(update={"question": cases[0].question})
    with pytest.raises(ValueError, match="fixture question"):
        workflow.invoke(8102, 7102, cases[1].question, cases[1].answer_mode)


def test_offline_cli_rejects_unsupported_reordered_fixture(tmp_path, capsys) -> None:
    cases = json.loads((FIXTURES / "qa_eval_cases.json").read_text(encoding="utf-8"))
    (tmp_path / "reordered.json").write_text(json.dumps(list(reversed(cases))), encoding="utf-8")

    with pytest.raises(SystemExit) as error:
        main([str(tmp_path / "reordered.json"), "--offline"])

    assert error.value.code == 2
    assert "canonical seven-case fixture" in capsys.readouterr().err


def test_offline_cli_returns_nonzero_when_an_automatic_rule_fails(monkeypatch) -> None:
    monkeypatch.setattr(
        "app.eval.qa_runner.run_offline",
        lambda _: {
            "results": [],
            "summary": {
                "structure_complete_rate": 0.0,
                "citation_labels_present_rate": 1.0,
                "required_evidence_hit_rate": 1.0,
                "forbidden_behavior_free_rate": 1.0,
                "refusal_correct_rate": 1.0,
                "inference_notice_rate": 1.0,
                "behavior_correct_rate": 1.0,
                "acceptable_threshold_met": None,
                "citation_threshold_met": None,
            },
        },
    )

    assert main(["fixtures/qa_eval_cases.json", "--offline"]) == 1


def test_offline_cli_returns_nonzero_when_behavior_contract_fails(monkeypatch) -> None:
    monkeypatch.setattr(
        "app.eval.qa_runner.run_offline",
        lambda _: {
            "results": [],
            "summary": {
                "structure_complete_rate": 1.0,
                "citation_labels_present_rate": 1.0,
                "required_evidence_hit_rate": 1.0,
                "forbidden_behavior_free_rate": 1.0,
                "refusal_correct_rate": 1.0,
                "inference_notice_rate": 1.0,
                "behavior_correct_rate": 0.0,
                "acceptable_threshold_met": None,
                "citation_threshold_met": None,
            },
        },
    )

    assert main(["fixtures/qa_eval_cases.json", "--offline"]) == 1


def test_live_cli_succeeds_after_writing_report_even_when_cases_fail(monkeypatch, tmp_path) -> None:
    summary = type(
        "Summary",
        (),
        {
            "model_dump": lambda self, mode: {
                "structure_complete_rate": 0.0,
                "citation_labels_present_rate": 0.0,
                "required_evidence_hit_rate": 0.0,
                "forbidden_behavior_free_rate": 1.0,
                "refusal_correct_rate": 0.0,
                "inference_notice_rate": 0.0,
                "behavior_correct_rate": 0.0,
                "acceptable_threshold_met": None,
                "citation_threshold_met": None,
                "quality_gate_passed": False,
            }
        },
    )()
    monkeypatch.setattr(
        "app.eval.qa_runner.run_live",
        lambda *_args: type("Report", (), {"summary": summary})(),
    )

    assert main(
        [
            "cases.json",
            "--live",
            "--knowledge-base-id",
            "3019",
            "--session-id-base",
            "900000",
            "--output",
            str(tmp_path / "raw.json"),
        ]
    ) == 0


@pytest.mark.parametrize(
    ("require_gate", "quality_gate_passed", "expected_exit"),
    [(False, False, 0), (True, True, 0), (True, False, 1)],
)
def test_score_report_cli_exit_depends_only_on_requested_quality_gate(
    monkeypatch, tmp_path, require_gate: bool, quality_gate_passed: bool, expected_exit: int
) -> None:
    payload = {
        "structure_complete_rate": 0.0,
        "citation_labels_present_rate": 0.0,
        "required_evidence_hit_rate": 0.0,
        "forbidden_behavior_free_rate": 0.0,
        "refusal_correct_rate": 1.0,
        "inference_notice_rate": 1.0,
        "behavior_correct_rate": 0.0,
        "acceptable_threshold_met": True,
        "citation_threshold_met": True,
        "quality_gate_passed": quality_gate_passed,
    }
    summary = type("Summary", (), {"model_dump": lambda self, mode: payload})()
    monkeypatch.setattr(
        "app.eval.qa_runner.score_live_report",
        lambda *_args: type("Report", (), {"summary": summary})(),
    )
    args = [
        "cases.json",
        "--score-report",
        "raw.json",
        "--review-path",
        "review.json",
        "--output",
        str(tmp_path / "scored.json"),
    ]
    if require_gate:
        args.append("--require-quality-gate")

    assert main(args) == expected_exit


def test_score_report_cli_quality_gate_is_not_blocked_by_smoke_behavior_rate(
    tmp_path,
) -> None:
    cases = load_cases(FIXTURES / "qa_eval_50_cases.json")
    by_question = {item.question: item for item in cases}

    class Workflow:
        def invoke(self, _session_id, _knowledge_base_id, question, _answer_mode) -> AgentResult:
            item = by_question[question]
            if item.expected_behavior == "refuse":
                return refused_result()
            result = answered_result()
            if item.expected_behavior == "answer_with_inference_notice":
                result.answer = f"{result.answer}\n\n{INFERENCE_NOTICE}"
            return result

    raw_report = run_live_cases(
        cases=cases,
        workflow=Workflow(),
        knowledge_base_id=3019,
        session_id_base=900000,
        metadata=live_metadata(cases),
    )
    raw_report.results = [
        item.model_copy(update={"behavior_correct": False}) for item in raw_report.results
    ]
    raw_report.summary = summarize(raw_report.results)
    case_path = tmp_path / "cases.json"
    raw_path = tmp_path / "raw.json"
    review_path = tmp_path / "review.json"
    case_path.write_text(
        json.dumps([item.model_dump(mode="json") for item in cases]), encoding="utf-8"
    )
    raw_path.write_text(raw_report.model_dump_json(indent=2), encoding="utf-8")
    review_path.write_text(
        json.dumps(
            [
                {
                    "case_id": item.case_id,
                    "acceptable": True,
                    "citation_hit": True,
                    "evidence_level_consistent": True,
                }
                | ({"behavior_correct": True} if item.category == "conflict" else {})
                for item in cases
            ]
        ),
        encoding="utf-8",
    )
    args = [
        str(case_path),
        "--score-report",
        str(raw_path),
        "--review-path",
        str(review_path),
        "--output",
        str(tmp_path / "scored.json"),
    ]

    assert main(args) == 0
    assert main([*args[:-1], str(tmp_path / "gated.json"), "--require-quality-gate"]) == 0
    scored = json.loads((tmp_path / "gated.json").read_text(encoding="utf-8"))
    assert scored["summary"]["behavior_correct_rate"] == 0.0
    assert scored["summary"]["quality_gate_passed"] is True


def test_behavior_markers_in_suggested_reading_do_not_count() -> None:
    answer = HEADINGS.replace("Dataset A", "Dataset B", 2).replace(
        "Read the methods section.", "Dataset A"
    )

    assert evaluate_case(case(), answered_result(answer)).behavior_correct is False


def test_conflict_views_require_separate_evidence_labels() -> None:
    conflict_case = case(
        category="conflict",
        expected_behavior="list_conflicting_views",
        required_evidence=["paper-4001-v1-chunk-0", "paper-4002-v1-chunk-0"],
    )
    result = answered_result(
        "## 结论\n观点 A：有效。 [C1]\n观点 B：有限。 [C1]\n\n"
        "## 依据\n其他证据。 [C2]\n\n## 引用来源\n- [C1]\n- [C2]\n\n"
        "## 建议补充阅读\n- 无\n\n## 未找到证据的部分\n- 无"
    )
    result.citations = [
        citation("C1", "paper-4001-v1-chunk-0"),
        citation("C2", "paper-4002-v1-chunk-0"),
    ]

    assert evaluate_case(conflict_case, result).behavior_correct is False


@pytest.mark.parametrize(
    ("category", "expected_behavior", "markers"),
    [
        ("experiment_design", "library_grounded_experiment_design", ("Baseline：", "数据集：", "消融：")),
        ("review", "evidence_grounded_review", ("路线 1：", "路线 2：")),
    ],
)
def test_experiment_and_review_markers_require_bound_evidence_labels(
    category: str, expected_behavior: str, markers: tuple[str, ...]
) -> None:
    behavior_case = case(
        category=category,
        expected_behavior=expected_behavior,
        required_evidence=["paper-4001-v1-chunk-0", "paper-4002-v1-chunk-0"],
    )
    marker_lines = "\n".join(f"{marker} 主张。 [C1]" for marker in markers)
    result = answered_result(
        f"## 结论\n{marker_lines}\n\n"
        "## 依据\n其他证据。 [C2]\n\n## 引用来源\n- [C1]\n- [C2]\n\n"
        "## 建议补充阅读\n- 无\n\n## 未找到证据的部分\n- 无"
    )
    result.citations = [
        citation("C1", "paper-4001-v1-chunk-0"),
        citation("C2", "paper-4002-v1-chunk-0"),
    ]

    assert evaluate_case(behavior_case, result).behavior_correct is False


def test_generic_run_uses_index_identity_not_offline_fixture_ids(tmp_path) -> None:
    class RecordingWorkflow:
        def __init__(self) -> None:
            self.calls: list[tuple[int, int]] = []

        def invoke(self, session_id, knowledge_base_id, question, answer_mode) -> AgentResult:
            self.calls.append((session_id, knowledge_base_id))
            return answered_result()

    case_path = tmp_path / "one-case.json"
    case_path.write_text(json.dumps([case().model_dump(mode="json")]), encoding="utf-8")
    workflow = RecordingWorkflow()

    run(case_path, workflow)

    assert workflow.calls == [(1, 1)]


def test_quality_gate_requires_review_for_every_case() -> None:
    results = [
        QaEvalResult(
            case_id=f"EVAL-50-{index:03d}",
            category="factual_qa",
            structure_complete=True,
            citation_labels_present=True,
            required_evidence_hit=True,
            forbidden_behavior_found=False,
            refusal_correct=True,
            inference_notice_present=False,
            behavior_correct=True,
        )
        for index in range(1, 51)
    ]
    results[0] = results[0].model_copy(
        update={
            "acceptable": True,
            "citation_hit": True,
            "evidence_level_consistent": True,
        }
    )

    summary = summarize(results)

    assert summary.human_review_complete is False
    assert summary.quality_gate_passed is False


def test_reviewed_50_case_quality_gate_applies_human_metrics(tmp_path) -> None:
    categories = (
        ["refusal"] * 5
        + ["inference"] * 5
        + ["conflict"] * 10
        + ["citation"] * 10
        + ["factual_qa"] * 20
    )
    results = [
        QaEvalResult(
            case_id=f"EVAL-50-{index:03d}",
            category=category,
            structure_complete=True,
            citation_labels_present=True,
            required_evidence_hit=True,
            forbidden_behavior_found=False,
            refusal_correct=True,
            inference_notice_present=category == "inference",
            behavior_correct=True,
        )
        for index, category in enumerate(categories, start=1)
    ]
    review_path = tmp_path / "review.json"
    review_path.write_text(
        json.dumps(
            [
                {
                    "case_id": result.case_id,
                    "acceptable": True,
                    "citation_hit": result.category != "refusal",
                    "evidence_level_consistent": True,
                }
                | ({"behavior_correct": True} if result.category == "conflict" else {})
                for result in results
            ]
        ),
        encoding="utf-8",
    )

    reviewed = apply_human_review(results, review_path, require_complete=True)
    summary = summarize(reviewed)

    assert reviewed[0].acceptable is True
    assert reviewed[0].evidence_level_consistent is True
    assert reviewed[10].human_behavior_correct is True
    assert summary.total == 50
    assert summary.expert_case_count_met is True
    assert summary.acceptable_threshold_met is True
    assert summary.citation_threshold_met is True
    assert summary.refusal_threshold_met is True
    assert summary.inference_threshold_met is True
    assert summary.conflict_threshold_met is True
    assert summary.evidence_level_threshold_met is True
    assert summary.quality_gate_passed is True
    assert summarize(reviewed[:49]).quality_gate_passed is False


def test_complete_human_review_requires_conflict_confirmation(tmp_path) -> None:
    results = [
        QaEvalResult(
            case_id=f"EVAL-{number:03d}",
            category=category,
            structure_complete=True,
            citation_labels_present=True,
            required_evidence_hit=True,
            forbidden_behavior_found=False,
            refusal_correct=True,
            inference_notice_present=False,
            behavior_correct=True,
        )
        for number, category in enumerate(("factual_qa", "conflict"), start=1)
    ]
    review_path = tmp_path / "review.json"
    review_path.write_text(
        json.dumps(
            [
                {
                    "case_id": result.case_id,
                    "acceptable": True,
                    "citation_hit": True,
                    "evidence_level_consistent": True,
                }
                for result in results
            ]
        ),
        encoding="utf-8",
    )

    with pytest.raises(ValueError, match="behavior_correct"):
        apply_human_review(results, review_path, require_complete=True)


def test_complete_human_review_rejects_duplicate_result_case_ids(tmp_path) -> None:
    result = QaEvalResult(
        case_id="EVAL-001",
        category="factual_qa",
        structure_complete=True,
        citation_labels_present=True,
        required_evidence_hit=True,
        forbidden_behavior_found=False,
        refusal_correct=True,
        inference_notice_present=False,
        behavior_correct=True,
    )
    review_path = tmp_path / "review.json"
    review_path.write_text(
        json.dumps(
            [
                {
                    "case_id": "EVAL-001",
                    "acceptable": True,
                    "citation_hit": True,
                    "evidence_level_consistent": True,
                }
            ]
        ),
        encoding="utf-8",
    )

    with pytest.raises(ValueError, match="duplicate result case_id"):
        apply_human_review([result, result], review_path, require_complete=True)


def test_human_conflict_review_does_not_overwrite_automatic_behavior(tmp_path) -> None:
    result = QaEvalResult(
        case_id="EVAL-001",
        category="conflict",
        structure_complete=True,
        citation_labels_present=True,
        required_evidence_hit=True,
        forbidden_behavior_found=False,
        refusal_correct=True,
        inference_notice_present=False,
        behavior_correct=True,
    )
    review_path = tmp_path / "review.json"
    review_path.write_text(
        json.dumps(
            [
                {
                    "case_id": "EVAL-001",
                    "acceptable": True,
                    "citation_hit": True,
                    "evidence_level_consistent": True,
                    "behavior_correct": False,
                }
            ]
        ),
        encoding="utf-8",
    )

    reviewed = apply_human_review([result], review_path, require_complete=True)

    assert reviewed[0].behavior_correct is True
    assert reviewed[0].human_behavior_correct is False


def test_human_behavior_review_is_rejected_for_non_conflict_case(tmp_path) -> None:
    result = QaEvalResult(
        case_id="EVAL-001",
        category="factual_qa",
        structure_complete=True,
        citation_labels_present=True,
        required_evidence_hit=True,
        forbidden_behavior_found=False,
        refusal_correct=True,
        inference_notice_present=False,
        behavior_correct=True,
    )
    review_path = tmp_path / "review.json"
    review_path.write_text(
        json.dumps([{"case_id": "EVAL-001", "behavior_correct": True}]), encoding="utf-8"
    )

    with pytest.raises(ValueError, match="behavior_correct.*conflict"):
        apply_human_review([result], review_path)
