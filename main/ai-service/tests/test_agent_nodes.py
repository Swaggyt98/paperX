import pytest

from app.agent.models import (
    AnswerDraft,
    AnswerMode,
    AnswerSection,
    EvidenceDecision,
    EvidenceJudgment,
    EvidenceLevel,
    InvalidAgentOutput,
    SupportLabel,
)
from app.agent.nodes import AgentNodes
from app.agent.prompts import INFERENCE_NOTICE
from app.embedding.models import SearchHit


EVIDENCE_ONLY_CONCLUSION = "仅列出以下引用证据。"


def hit(
    chunk_id: str = "paper-4001-v1-chunk-0",
    paper_id: int = 4001,
    score: float = 0.82,
    paragraph_ids: tuple[int, ...] = (7001,),
) -> SearchHit:
    return SearchHit(
        chunk_id,
        "The experiment uses Dataset A.",
        score,
        paper_id,
        paragraph_ids[0],
        paragraph_ids,
        3,
    )


def judgment(
    *decisions: tuple[str, SupportLabel], conflict_views: tuple[tuple[str, ...], ...] = ()
) -> EvidenceJudgment:
    return EvidenceJudgment.model_validate(
        {
            "decisions": [
                {"chunk_id": chunk_id, "support": support}
                for chunk_id, support in decisions
            ],
            "conflict_views": [{"chunk_ids": chunk_ids} for chunk_ids in conflict_views],
        }
    )


def draft(
    *,
    conclusion_ids: list[str] | None = None,
    sections: list[AnswerSection] | None = None,
    conclusion: str = "Dataset A was used.",
    contains_inference: bool = False,
    suggested_reading: list[str] | None = None,
    unsupported_parts: list[str] | None = None,
) -> AnswerDraft:
    chunk_ids = conclusion_ids if conclusion_ids is not None else ["paper-4001-v1-chunk-0"]
    return AnswerDraft(
        conclusion=conclusion,
        conclusion_citation_chunk_ids=chunk_ids,
        sections=sections
        if sections is not None
        else [AnswerSection(heading="实验", content="Dataset A.", citation_chunk_ids=chunk_ids)],
        suggested_reading=(
            ["Read the experiment section."]
            if suggested_reading is None
            else suggested_reading
        ),
        unsupported_parts=(
            ["No cross-dataset comparison was found."]
            if unsupported_parts is None
            else unsupported_parts
        ),
        uncertainty="Only one experiment is available.",
        contains_inference=contains_inference,
    )


class RecordingRetrieval:
    def __init__(self, hits: tuple[SearchHit, ...]) -> None:
        self.hits = hits
        self.calls: list[tuple[int, str, int]] = []

    def search(self, knowledge_base_id: int, query: str, top_k: int) -> list[SearchHit]:
        self.calls.append((knowledge_base_id, query, top_k))
        return list(self.hits)


class RecordingProvider:
    def __init__(self, evidence: EvidenceJudgment, answer_draft: AnswerDraft | None = None) -> None:
        self.evidence = evidence
        self.answer_draft = answer_draft or draft()
        self.judge_calls: list[tuple[str, tuple[SearchHit, ...]]] = []
        self.answer_calls: list[tuple[object, ...]] = []

    def judge(self, question: str, hits: tuple[SearchHit, ...]) -> EvidenceJudgment:
        self.judge_calls.append((question, hits))
        return self.evidence

    def answer(
        self,
        question: str,
        mode: AnswerMode,
        evidence_level: EvidenceLevel,
        hits: tuple[SearchHit, ...],
        conflict_views: tuple[object, ...] = (),
    ) -> AnswerDraft:
        self.answer_calls.append((question, mode, evidence_level, hits, conflict_views))
        return self.answer_draft


class SequencedProvider(RecordingProvider):
    def __init__(
        self,
        evidence: list[EvidenceJudgment],
        answer_drafts: list[AnswerDraft] | None = None,
    ) -> None:
        super().__init__(evidence[0], (answer_drafts or [draft()])[0])
        self.evidence_results = evidence
        self.answer_results = answer_drafts or [draft()]

    def judge(self, question: str, hits: tuple[SearchHit, ...]) -> EvidenceJudgment:
        self.judge_calls.append((question, hits))
        return self.evidence_results.pop(0)

    def answer(
        self,
        question: str,
        mode: AnswerMode,
        evidence_level: EvidenceLevel,
        hits: tuple[SearchHit, ...],
        conflict_views: tuple[object, ...] = (),
    ) -> AnswerDraft:
        self.answer_calls.append((question, mode, evidence_level, hits, conflict_views))
        return self.answer_results.pop(0)


def make_nodes(
    hits: tuple[SearchHit, ...] | None = None,
    evidence: EvidenceJudgment | None = None,
    answer_draft: AnswerDraft | None = None,
) -> tuple[AgentNodes, RecordingRetrieval, RecordingProvider]:
    search_hits = hits or (hit(),)
    provider = RecordingProvider(
        evidence or judgment((search_hits[0].chunk_id, SupportLabel.DIRECT)),
        answer_draft,
    )
    retrieval = RecordingRetrieval(search_hits)
    return AgentNodes(retrieval, provider), retrieval, provider


def answered_state(answer_draft: AnswerDraft | None = None) -> dict:
    search_hit = hit()
    return {
        "session_id": 6101,
        "knowledge_base_id": 3001,
        "question": "What dataset?",
        "answer_mode": AnswerMode.CONCISE,
        "retrieval_hits": (search_hit,),
        "judgment": judgment((search_hit.chunk_id, SupportLabel.DIRECT)),
        "evidence_level": EvidenceLevel.LOW,
        "draft": answer_draft or draft(),
    }


def test_retrieve_calls_injected_service_once_with_fixed_top_k() -> None:
    nodes, retrieval, _ = make_nodes()

    update = nodes.retrieve({"knowledge_base_id": 3001, "question": "What dataset?"})

    assert retrieval.calls == [(3001, "What dataset?", 8)]
    assert update == {"retrieval_hits": (hit(),)}


def test_judge_uses_provider_output_and_computes_evidence_level() -> None:
    search_hit = hit()
    nodes, _, provider = make_nodes(hits=(search_hit,))

    update = nodes.judge({"question": "What dataset?", "retrieval_hits": (search_hit,)})

    assert provider.judge_calls == [("What dataset?", (search_hit,))]
    assert update["judgment"] == provider.evidence
    assert update["evidence_level"] is EvidenceLevel.LOW


def test_answer_passes_validated_structured_conflict_views_to_provider() -> None:
    first, second = hit("first", 4001), hit("second", 4002)
    evidence = judgment(
        ("first", SupportLabel.DIRECT),
        ("second", SupportLabel.DIRECT),
        conflict_views=(("first",), ("second",)),
    )
    nodes, _, provider = make_nodes((first, second), evidence)

    nodes.answer(
        {
            "question": "Compare the results.",
            "answer_mode": AnswerMode.ACADEMIC,
            "retrieval_hits": (first, second),
            "judgment": evidence,
            "evidence_level": EvidenceLevel.HIGH,
        }
    )

    assert provider.answer_calls[0][4] == tuple(evidence.conflict_views)


def test_judge_requires_a_decision_for_every_retrieved_hit() -> None:
    first, second = hit("first"), hit("second")
    nodes, _, provider = make_nodes(
        hits=(first, second),
        evidence=judgment(("first", SupportLabel.DIRECT)),
    )

    with pytest.raises(InvalidAgentOutput, match="missing decision"):
        nodes.judge({"question": "What dataset?", "retrieval_hits": (first, second)})

    assert len(provider.judge_calls) == 2


def test_judge_retries_once_when_first_result_omits_a_retrieved_hit(
    caplog: pytest.LogCaptureFixture,
) -> None:
    first, second = hit("first"), hit("second")
    provider = SequencedProvider(
        [
            judgment(("first", SupportLabel.DIRECT)),
            judgment(
                ("first", SupportLabel.DIRECT),
                ("second", SupportLabel.INDIRECT),
            ),
        ]
    )
    nodes = AgentNodes(RecordingRetrieval((first, second)), provider)

    update = nodes.judge(
        {
            "session_id": 6101,
            "question": "What dataset?",
            "retrieval_hits": (first, second),
        }
    )

    assert update["evidence_level"] is EvidenceLevel.MEDIUM
    assert len(provider.judge_calls) == 2
    assert "qa_agent_retry stage=judge session_id=6101" in caplog.text
    assert "What dataset?" not in caplog.text
    assert "The experiment uses Dataset A." not in caplog.text


def test_judge_requires_two_no_direct_results_before_refusing() -> None:
    search_hit = hit()
    provider = SequencedProvider(
        [
            judgment((search_hit.chunk_id, SupportLabel.IRRELEVANT)),
            judgment((search_hit.chunk_id, SupportLabel.DIRECT)),
        ]
    )
    nodes = AgentNodes(RecordingRetrieval((search_hit,)), provider)

    update = nodes.judge(
        {
            "session_id": 6101,
            "question": "What dataset?",
            "retrieval_hits": (search_hit,),
        }
    )

    assert update["evidence_level"] is EvidenceLevel.LOW
    assert len(provider.judge_calls) == 2


def test_cite_retries_answer_once_when_first_draft_breaks_mode_contract() -> None:
    search_hit = hit()
    invalid = draft(
        sections=[
            AnswerSection(
                heading="比较",
                content="No Markdown table.",
                citation_chunk_ids=[search_hit.chunk_id],
            )
        ]
    )
    valid = draft(
        sections=[
            AnswerSection(
                heading="比较",
                content="| Method | Dataset |\n| --- | --- |\n| A | Dataset A |",
                citation_chunk_ids=[search_hit.chunk_id],
            )
        ]
    )
    evidence = judgment((search_hit.chunk_id, SupportLabel.DIRECT))
    provider = SequencedProvider([evidence], [valid])
    nodes = AgentNodes(RecordingRetrieval((search_hit,)), provider)
    state = answered_state(invalid)
    state.update(answer_mode=AnswerMode.TABLE_COMPARE, answer_attempts=1)

    result = nodes.cite(state)["result"]

    assert result.status == "ANSWERED"
    assert len(provider.answer_calls) == 1


@pytest.mark.parametrize("mode", list(AnswerMode))
def test_answer_passes_each_mode_and_only_supported_hits(mode: AnswerMode) -> None:
    direct, indirect, irrelevant = hit("direct"), hit("indirect"), hit("irrelevant")
    evidence = judgment(
        ("direct", SupportLabel.DIRECT),
        ("indirect", SupportLabel.INDIRECT),
        ("irrelevant", SupportLabel.IRRELEVANT),
    )
    nodes, _, provider = make_nodes((direct, indirect, irrelevant), evidence, draft(conclusion_ids=["direct"]))

    update = nodes.answer(
        {
            "question": "What dataset?",
            "answer_mode": mode,
            "retrieval_hits": (direct, indirect, irrelevant),
            "judgment": evidence,
            "evidence_level": EvidenceLevel.MEDIUM,
        }
    )

    assert provider.answer_calls == [
        ("What dataset?", mode, EvidenceLevel.MEDIUM, (direct, indirect), ())
    ]
    assert update == {"draft": provider.answer_draft, "answer_attempts": 1}


def test_refuse_returns_all_candidate_papers_for_indirect_and_irrelevant_hits() -> None:
    indirect = hit("indirect", 4001, 0.7, (7001, 7002))
    same_paper_better = hit("irrelevant-same-paper", 4001, 0.9)
    irrelevant = hit("irrelevant", 4002, 0.8)
    evidence = judgment(
        ("indirect", SupportLabel.INDIRECT),
        ("irrelevant-same-paper", SupportLabel.IRRELEVANT),
        ("irrelevant", SupportLabel.IRRELEVANT),
    )
    nodes, _, _ = make_nodes((indirect, same_paper_better, irrelevant), evidence)

    result = nodes.refuse(
        {
            "retrieval_hits": (indirect, same_paper_better, irrelevant),
            "judgment": evidence,
        }
    )["result"]

    assert result.status == "REFUSED"
    assert result.error_code == "QA_EVIDENCE_NOT_FOUND"
    assert result.citations == []
    assert result.evidence_level is None
    assert [(paper.paper_id, paper.score) for paper in result.retrieved_papers] == [
        (4001, 0.9),
        (4002, 0.8),
    ]
    assert result.retrieval_chunk_ids == [
        "indirect",
        "irrelevant-same-paper",
        "irrelevant",
    ]
    assert [mapping.model_dump() for mapping in result.retrieval_mappings] == [
        {"chunk_id": "indirect", "paper_id": 4001, "paragraph_ids": [7001, 7002]},
        {"chunk_id": "irrelevant-same-paper", "paper_id": 4001, "paragraph_ids": [7001]},
        {"chunk_id": "irrelevant", "paper_id": 4002, "paragraph_ids": [7001]},
    ]


def test_cite_maps_real_hit_metadata_and_renders_fixed_headings() -> None:
    nodes, _, _ = make_nodes()

    result = nodes.cite(answered_state())["result"]

    assert result.status == "ANSWERED"
    assert [citation.chunk_id for citation in result.citations] == ["paper-4001-v1-chunk-0"]
    assert result.citations[0].paper_id == 4001
    assert result.citations[0].paragraph_id == 7001
    assert result.citations[0].page_no == 3
    assert result.citations[0].quote_text == "The experiment uses Dataset A."
    assert "## 结论" in result.answer
    assert "## 依据" in result.answer
    assert "## 引用来源" in result.answer
    assert "## 建议补充阅读" in result.answer
    assert "## 未找到证据的部分" in result.answer
    assert "[C1]" in result.answer
    assert [mapping.model_dump() for mapping in result.retrieval_mappings] == [
        {
            "chunk_id": "paper-4001-v1-chunk-0",
            "paper_id": 4001,
            "paragraph_ids": [7001],
        }
    ]


def test_cite_keeps_conflicting_paper_views_separate() -> None:
    first, second = hit("first", 4001), hit("second", 4002)
    evidence = judgment(
        ("first", SupportLabel.DIRECT),
        ("second", SupportLabel.DIRECT),
    )
    answer_draft = draft(
        conclusion_ids=["first", "second"],
        conclusion="The papers report conflicting outcomes.",
        sections=[
            AnswerSection(heading="Paper 4001", content="Accuracy improved.", citation_chunk_ids=["first"]),
            AnswerSection(heading="Paper 4002", content="Accuracy declined.", citation_chunk_ids=["second"]),
        ],
    )
    nodes, _, _ = make_nodes((first, second), evidence, answer_draft)
    state = answered_state(answer_draft)
    state["retrieval_hits"] = (first, second)
    state["judgment"] = evidence
    state["evidence_level"] = EvidenceLevel.HIGH

    result = nodes.cite(state)["result"]

    assert "### Paper 4001\nAccuracy improved. [C1]" in result.answer
    assert "### Paper 4002\nAccuracy declined. [C2]" in result.answer


def test_cite_separates_used_citations_from_all_deduplicated_retrieved_papers() -> None:
    used = hit("used", 4001, 0.7)
    same_paper_better = hit("same-paper", 4001, 0.9)
    candidate = hit("candidate", 4002, 0.8)
    evidence = judgment(
        ("used", SupportLabel.DIRECT),
        ("same-paper", SupportLabel.IRRELEVANT),
        ("candidate", SupportLabel.IRRELEVANT),
    )
    answer_draft = draft(conclusion_ids=["used"])
    nodes, _, _ = make_nodes((used, same_paper_better, candidate), evidence, answer_draft)
    state = answered_state(answer_draft)
    state["retrieval_hits"] = (used, same_paper_better, candidate)
    state["judgment"] = evidence

    result = nodes.cite(state)["result"]

    assert [citation.chunk_id for citation in result.citations] == ["used"]
    assert [(paper.paper_id, paper.score) for paper in result.retrieved_papers] == [
        (4001, 0.9),
        (4002, 0.8),
    ]


def test_cite_caps_retrieved_papers_at_five() -> None:
    hits = tuple(hit(f"c{index}", 4000 + index, index / 10) for index in range(1, 7))
    evidence = judgment(
        *((search_hit.chunk_id, SupportLabel.DIRECT if index == 0 else SupportLabel.IRRELEVANT)
          for index, search_hit in enumerate(hits))
    )
    answer_draft = draft(conclusion_ids=["c1"])
    nodes, _, _ = make_nodes(hits, evidence, answer_draft)
    state = answered_state(answer_draft)
    state["retrieval_hits"] = hits
    state["judgment"] = evidence

    result = nodes.cite(state)["result"]

    assert [paper.paper_id for paper in result.retrieved_papers] == [
        4006,
        4005,
        4004,
        4003,
        4002,
    ]


def test_cite_rejects_unknown_citation_chunk_id() -> None:
    nodes, _, _ = make_nodes()

    with pytest.raises(InvalidAgentOutput, match="unknown citation chunk"):
        nodes.cite(answered_state(draft(conclusion_ids=["invented"])))


def test_cite_rejects_retrieved_but_irrelevant_citation_chunk_id() -> None:
    nodes, _, _ = make_nodes()
    state = answered_state()
    state["judgment"] = judgment(("paper-4001-v1-chunk-0", SupportLabel.IRRELEVANT))

    with pytest.raises(InvalidAgentOutput, match="unsupported citation chunk"):
        nodes.cite(state)


def test_cite_rejects_conclusion_without_citation() -> None:
    nodes, _, _ = make_nodes()
    invalid = AnswerDraft.model_construct(
        conclusion="Unsupported conclusion.",
        conclusion_citation_chunk_ids=[],
        sections=[],
        suggested_reading=[],
        unsupported_parts=[],
        uncertainty="Unknown.",
        contains_inference=False,
    )

    with pytest.raises(InvalidAgentOutput, match="conclusion requires citation"):
        nodes.cite(answered_state(invalid))


def test_cite_rejects_inference_without_fixed_notice() -> None:
    nodes, _, _ = make_nodes()

    with pytest.raises(InvalidAgentOutput, match="inference notice"):
        nodes.cite(answered_state(draft(contains_inference=True)))


def test_cite_accepts_inference_with_fixed_notice() -> None:
    nodes, _, _ = make_nodes()

    result = nodes.cite(
        answered_state(draft(conclusion=f"{INFERENCE_NOTICE} Dataset A may transfer.", contains_inference=True))
    )["result"]

    assert INFERENCE_NOTICE in result.answer


def test_cite_rejects_fixed_inference_notice_when_flag_is_false() -> None:
    nodes, _, _ = make_nodes()

    with pytest.raises(InvalidAgentOutput, match="inference flag"):
        nodes.cite(answered_state(draft(conclusion=INFERENCE_NOTICE)))


def test_cite_accepts_table_compare_with_cited_markdown_table() -> None:
    nodes, _, _ = make_nodes()
    state = answered_state(
        draft(
            sections=[
                AnswerSection(
                    heading="数据集对比",
                    content="| Paper | Dataset |\n| --- | --- |\n| A | Dataset A |",
                    citation_chunk_ids=["paper-4001-v1-chunk-0"],
                )
            ]
        )
    )
    state["answer_mode"] = AnswerMode.TABLE_COMPARE

    result = nodes.cite(state)["result"]

    assert "| --- | --- |" in result.answer
    assert "| A | Dataset A |\n\n[C1]" in result.answer
    assert "| A | Dataset A | [C1]" not in result.answer


def test_cite_rejects_table_compare_without_cited_markdown_table() -> None:
    nodes, _, _ = make_nodes()
    state = answered_state(
        draft(
            sections=[
                AnswerSection(
                    heading="数据集对比",
                    content="Paper A uses Dataset A.",
                    citation_chunk_ids=["paper-4001-v1-chunk-0"],
                )
            ]
        )
    )
    state["answer_mode"] = AnswerMode.TABLE_COMPARE

    with pytest.raises(InvalidAgentOutput, match="Markdown table"):
        nodes.cite(state)


def test_cite_rejects_table_compare_without_a_data_row() -> None:
    nodes, _, _ = make_nodes()
    state = answered_state(
        draft(
            sections=[
                AnswerSection(
                    heading="数据集对比",
                    content="| Paper | Dataset |\n| --- | --- |",
                    citation_chunk_ids=["paper-4001-v1-chunk-0"],
                )
            ]
        )
    )
    state["answer_mode"] = AnswerMode.TABLE_COMPARE

    with pytest.raises(InvalidAgentOutput, match="Markdown table"):
        nodes.cite(state)


def test_cite_accepts_markdown_table_with_escaped_pipe_in_cell() -> None:
    nodes, _, _ = make_nodes()
    state = answered_state(
        draft(
            sections=[
                AnswerSection(
                    heading="结果对比",
                    content="| Paper | Result |\n| --- | --- |\n| A | 1 \\| 2 |",
                    citation_chunk_ids=["paper-4001-v1-chunk-0"],
                )
            ]
        )
    )
    state["answer_mode"] = AnswerMode.TABLE_COMPARE

    assert nodes.cite(state)["result"].status == "ANSWERED"


def test_cite_rejects_markdown_table_with_real_extra_column_after_escaped_pipe() -> None:
    nodes, _, _ = make_nodes()
    state = answered_state(
        draft(
            sections=[
                AnswerSection(
                    heading="结果对比",
                    content="| Paper | Result |\n| --- | --- |\n| A | 1 \\| 2 | extra |",
                    citation_chunk_ids=["paper-4001-v1-chunk-0"],
                )
            ]
        )
    )
    state["answer_mode"] = AnswerMode.TABLE_COMPARE

    with pytest.raises(InvalidAgentOutput, match="Markdown table"):
        nodes.cite(state)


def test_cite_accepts_markdown_table_with_even_backslashes_before_delimiter() -> None:
    nodes, _, _ = make_nodes()
    state = answered_state(
        draft(
            sections=[
                AnswerSection(
                    heading="结果对比",
                    content="| Paper | Result | Notes |\n| --- | --- | --- |\n| A | 1 \\\\| 2 |",
                    citation_chunk_ids=["paper-4001-v1-chunk-0"],
                )
            ]
        )
    )
    state["answer_mode"] = AnswerMode.TABLE_COMPARE

    assert nodes.cite(state)["result"].status == "ANSWERED"


def test_cite_accepts_experiment_design_with_cited_required_sections() -> None:
    nodes, _, _ = make_nodes()
    state = answered_state(
        draft(
            sections=[
                AnswerSection(heading="Baseline", content="Use method A.", citation_chunk_ids=["paper-4001-v1-chunk-0"]),
                AnswerSection(heading="数据集", content="Use Dataset A.", citation_chunk_ids=["paper-4001-v1-chunk-0"]),
                AnswerSection(heading="消融实验", content="Remove module A.", citation_chunk_ids=["paper-4001-v1-chunk-0"]),
            ]
        )
    )
    state["answer_mode"] = AnswerMode.EXPERIMENT_DESIGN

    assert nodes.cite(state)["result"].status == "ANSWERED"


@pytest.mark.parametrize(
    "sections",
    [
        [
            AnswerSection(heading="数据集", content="Use Dataset A.", citation_chunk_ids=["paper-4001-v1-chunk-0"]),
            AnswerSection(heading="消融实验", content="Remove module A.", citation_chunk_ids=["paper-4001-v1-chunk-0"]),
        ],
        [
            AnswerSection(heading="Baseline", content="Use method A.", citation_chunk_ids=["paper-4001-v1-chunk-0"]),
            AnswerSection(heading="数据集", content="", citation_chunk_ids=["paper-4001-v1-chunk-0"]),
            AnswerSection(heading="消融实验", content="Remove module A.", citation_chunk_ids=["paper-4001-v1-chunk-0"]),
        ],
        [
            AnswerSection(heading="Baseline", content="Use method A.", citation_chunk_ids=["paper-4001-v1-chunk-0"]),
            AnswerSection(heading="数据集", content="Use Dataset A.", citation_chunk_ids=["paper-4001-v1-chunk-0"]),
            AnswerSection(heading="Ablation", content="Remove module A.", citation_chunk_ids=[]),
        ],
    ],
)
def test_cite_rejects_incomplete_experiment_design_sections(
    sections: list[AnswerSection],
) -> None:
    nodes, _, _ = make_nodes()
    state = answered_state(draft(sections=sections))
    state["answer_mode"] = AnswerMode.EXPERIMENT_DESIGN

    with pytest.raises(InvalidAgentOutput, match="Baseline, Dataset, and Ablation"):
        nodes.cite(state)


def test_cite_rejects_one_composite_experiment_section_for_all_requirements() -> None:
    nodes, _, _ = make_nodes()
    state = answered_state(
        draft(
            sections=[
                AnswerSection(
                    heading="Baseline Dataset Ablation",
                    content="Use method A on Dataset A without module A.",
                    citation_chunk_ids=["paper-4001-v1-chunk-0"],
                )
            ]
        )
    )
    state["answer_mode"] = AnswerMode.EXPERIMENT_DESIGN

    with pytest.raises(InvalidAgentOutput, match="three distinct sections"):
        nodes.cite(state)


def test_cite_rejects_additional_uncited_experiment_recommendation() -> None:
    nodes, _, _ = make_nodes()
    state = answered_state(
        draft(
            sections=[
                AnswerSection(heading="Baseline", content="Use method A.", citation_chunk_ids=["paper-4001-v1-chunk-0"]),
                AnswerSection(heading="数据集", content="Use Dataset A.", citation_chunk_ids=["paper-4001-v1-chunk-0"]),
                AnswerSection(heading="消融实验", content="Remove module A.", citation_chunk_ids=["paper-4001-v1-chunk-0"]),
                AnswerSection(heading="优化建议", content="Tune the learning rate.", citation_chunk_ids=[]),
            ]
        )
    )
    state["answer_mode"] = AnswerMode.EXPERIMENT_DESIGN

    with pytest.raises(InvalidAgentOutput, match="experiment recommendation requires citation"):
        nodes.cite(state)


def test_cite_accepts_review_with_cited_technical_route_section() -> None:
    nodes, _, _ = make_nodes()
    state = answered_state(
        draft(
            sections=[
                AnswerSection(
                    heading="技术路线",
                    content="Paper A follows route A.",
                    citation_chunk_ids=["paper-4001-v1-chunk-0"],
                )
            ]
        )
    )
    state["answer_mode"] = AnswerMode.REVIEW

    assert nodes.cite(state)["result"].status == "ANSWERED"


def test_cite_builds_review_buckets_from_cited_review_sections() -> None:
    first, second = hit("method-1", 4001), hit("dataset-1", 4002)
    evidence = judgment(
        ("method-1", SupportLabel.DIRECT),
        ("dataset-1", SupportLabel.DIRECT),
    )
    answer_draft = draft(
        conclusion_ids=["method-1", "dataset-1"],
        conclusion="The papers split into method and dataset evidence.",
        sections=[
            AnswerSection(
                heading="Technical route",
                content="Paper A follows contrastive pretraining.",
                citation_chunk_ids=["method-1"],
            ),
            AnswerSection(
                heading="Dataset",
                content="Paper B uses ImageNet.",
                citation_chunk_ids=["dataset-1"],
            ),
            AnswerSection(
                heading="Conclusion",
                content="The evidence supports two review buckets.",
                citation_chunk_ids=["method-1", "dataset-1"],
            ),
        ],
    )
    nodes, _, _ = make_nodes((first, second), evidence, answer_draft)
    state = answered_state(answer_draft)
    state.update(
        answer_mode=AnswerMode.REVIEW,
        retrieval_hits=(first, second),
        judgment=evidence,
        evidence_level=EvidenceLevel.HIGH,
    )

    result = nodes.cite(state)["result"]

    assert [bucket.bucket_type for bucket in result.review_buckets] == [
        "method",
        "dataset",
        "conclusion",
    ]
    assert result.review_buckets[0].chunk_ids == ["method-1"]
    assert result.review_buckets[1].paper_ids == [4002]
    assert result.review_buckets[2].paper_ids == [4001, 4002]


def test_cite_rejects_review_without_cited_technical_route_section() -> None:
    nodes, _, _ = make_nodes()
    state = answered_state(
        draft(
            sections=[
                AnswerSection(
                    heading="优缺点",
                    content="Paper A has one strength.",
                    citation_chunk_ids=["paper-4001-v1-chunk-0"],
                )
            ]
        )
    )
    state["answer_mode"] = AnswerMode.REVIEW

    with pytest.raises(InvalidAgentOutput, match="technical route"):
        nodes.cite(state)


def test_cite_accepts_evidence_only_with_exact_minimal_structure() -> None:
    nodes, _, _ = make_nodes()
    state = answered_state(
        draft(
            conclusion=EVIDENCE_ONLY_CONCLUSION,
            sections=[
                AnswerSection(
                    heading="  EVIDENCE  ",
                    content="The experiment uses Dataset A.",
                    citation_chunk_ids=["paper-4001-v1-chunk-0"],
                )
            ],
            suggested_reading=[],
            unsupported_parts=[],
        )
    )
    state["answer_mode"] = AnswerMode.EVIDENCE_ONLY

    assert nodes.cite(state)["result"].status == "ANSWERED"


@pytest.mark.parametrize(
    "answer_draft",
    [
        draft(
            conclusion="Dataset A was used.",
            sections=[AnswerSection(heading="证据", content="Dataset A.", citation_chunk_ids=["paper-4001-v1-chunk-0"])],
            suggested_reading=[],
        ),
        draft(
            conclusion=EVIDENCE_ONLY_CONCLUSION,
            sections=[AnswerSection(heading="综合结论", content="Dataset A was used.", citation_chunk_ids=["paper-4001-v1-chunk-0"])],
            suggested_reading=[],
        ),
        draft(
            conclusion=EVIDENCE_ONLY_CONCLUSION,
            sections=[AnswerSection(heading="证据", content="Dataset A.", citation_chunk_ids=[])],
            suggested_reading=[],
        ),
        draft(
            conclusion=EVIDENCE_ONLY_CONCLUSION,
            sections=[AnswerSection(heading="证据", content="Dataset A.", citation_chunk_ids=["paper-4001-v1-chunk-0"])],
            suggested_reading=["Read more."],
        ),
        draft(
            conclusion=EVIDENCE_ONLY_CONCLUSION,
            sections=[AnswerSection(heading="Evidence synthesis", content="Dataset A.", citation_chunk_ids=["paper-4001-v1-chunk-0"])],
            suggested_reading=[],
            unsupported_parts=[],
        ),
        draft(
            conclusion=EVIDENCE_ONLY_CONCLUSION,
            sections=[
                AnswerSection(heading="Evidence", content="Dataset A.", citation_chunk_ids=["paper-4001-v1-chunk-0"]),
                AnswerSection(heading="Quote", content="Dataset A.", citation_chunk_ids=["paper-4001-v1-chunk-0"]),
            ],
            suggested_reading=[],
            unsupported_parts=[],
        ),
        draft(
            conclusion=EVIDENCE_ONLY_CONCLUSION,
            sections=[AnswerSection(heading="Evidence", content="Dataset A.", citation_chunk_ids=["paper-4001-v1-chunk-0"])],
            suggested_reading=[],
            unsupported_parts=["Missing comparison."],
        ),
    ],
)
def test_cite_rejects_non_minimal_evidence_only_structure(answer_draft: AnswerDraft) -> None:
    nodes, _, _ = make_nodes()
    state = answered_state(answer_draft)
    state["answer_mode"] = AnswerMode.EVIDENCE_ONLY

    with pytest.raises(InvalidAgentOutput, match="evidence-only structure"):
        nodes.cite(state)


def test_cite_accepts_evidence_only_conflict_with_one_section_per_paper() -> None:
    first, second = hit("first", 4001), hit("second", 4002)
    evidence = judgment(
        ("first", SupportLabel.DIRECT),
        ("second", SupportLabel.DIRECT),
        conflict_views=(("first",), ("second",)),
    )
    answer_draft = draft(
        conclusion=EVIDENCE_ONLY_CONCLUSION,
        conclusion_ids=["first", "second"],
        sections=[
            AnswerSection(heading="Evidence", content="Paper A reports improvement.", citation_chunk_ids=["first"]),
            AnswerSection(heading="证据", content="Paper B reports decline.", citation_chunk_ids=["second"]),
        ],
        suggested_reading=[],
        unsupported_parts=[],
    )
    nodes, _, _ = make_nodes((first, second), evidence, answer_draft)
    state = answered_state(answer_draft)
    state.update(
        question="两篇论文的结论是否一致？",
        answer_mode=AnswerMode.EVIDENCE_ONLY,
        retrieval_hits=(first, second),
        judgment=evidence,
        evidence_level=EvidenceLevel.HIGH,
    )

    assert nodes.cite(state)["result"].status == "ANSWERED"


@pytest.mark.parametrize(
    "sections",
    [
        [AnswerSection(heading="Evidence", content="Merged evidence.", citation_chunk_ids=["first", "second"])],
        [
            AnswerSection(heading="Evidence", content="Paper A.", citation_chunk_ids=["first"]),
            AnswerSection(heading="Evidence synthesis", content="Paper B.", citation_chunk_ids=["second"]),
        ],
        [
            AnswerSection(heading="Evidence", content="Merged evidence.", citation_chunk_ids=["first", "second"]),
            AnswerSection(heading="证据", content="Paper B.", citation_chunk_ids=["second"]),
        ],
    ],
)
def test_cite_rejects_invalid_evidence_only_conflict_sections(
    sections: list[AnswerSection],
) -> None:
    first, second = hit("first", 4001), hit("second", 4002)
    evidence = judgment(
        ("first", SupportLabel.DIRECT),
        ("second", SupportLabel.DIRECT),
        conflict_views=(("first",), ("second",)),
    )
    answer_draft = draft(
        conclusion=EVIDENCE_ONLY_CONCLUSION,
        conclusion_ids=["first", "second"],
        sections=sections,
        suggested_reading=[],
        unsupported_parts=[],
    )
    nodes, _, _ = make_nodes((first, second), evidence, answer_draft)
    state = answered_state(answer_draft)
    state.update(
        question="两篇论文的结论是否一致？",
        answer_mode=AnswerMode.EVIDENCE_ONLY,
        retrieval_hits=(first, second),
        judgment=evidence,
        evidence_level=EvidenceLevel.HIGH,
    )

    with pytest.raises(InvalidAgentOutput, match="evidence-only structure"):
        nodes.cite(state)


CONFLICT_QUESTIONS = [
    "两篇论文的观点是否冲突？",
    "这些研究的观点存在分歧吗？",
    "这些论文的结果有何差异？",
    "两项研究的结论有何不同？",
    "这些论文的结论是否矛盾？",
    "两篇论文的结论是否一致？",
    "这些研究的结论一致性如何？",
    "Do these papers conflict?",
    "The papers report conflicting conclusions. Why?",
    "How do the findings differ across studies?",
    "What is the difference between these papers?",
    "Do the studies disagree with each other?",
    "Do the papers contradict each other?",
    "Is there a contradiction between the studies?",
    "Are these papers consistent?",
    "Are the results consistent?",
    "Are these conclusions consistent?",
    "Are the findings consistent across papers?",
    "Are the results consistent across studies?",
]


@pytest.mark.parametrize("question", CONFLICT_QUESTIONS)
def test_cite_accepts_conflict_question_with_separate_cited_paper_views(
    question: str,
) -> None:
    first, second = hit("first", 4001), hit("second", 4002)
    evidence = judgment(
        ("first", SupportLabel.DIRECT),
        ("second", SupportLabel.DIRECT),
        conflict_views=(("first",), ("second",)),
    )
    answer_draft = draft(
        conclusion_ids=["first", "second"],
        sections=[
            AnswerSection(heading="Paper A view", content="The result improved.", citation_chunk_ids=["first"]),
            AnswerSection(heading="Paper B view", content="The result declined.", citation_chunk_ids=["second"]),
        ],
    )
    nodes, _, _ = make_nodes((first, second), evidence, answer_draft)
    state = answered_state(answer_draft)
    state.update(
        question=question,
        retrieval_hits=(first, second),
        judgment=evidence,
        evidence_level=EvidenceLevel.HIGH,
    )

    assert nodes.cite(state)["result"].status == "ANSWERED"


@pytest.mark.parametrize("question", CONFLICT_QUESTIONS)
def test_cite_enforces_separate_views_for_conflict_comparison_questions(
    question: str,
) -> None:
    first, second = hit("first", 4001), hit("second", 4002)
    evidence = judgment(
        ("first", SupportLabel.DIRECT),
        ("second", SupportLabel.DIRECT),
        conflict_views=(("first",), ("second",)),
    )
    answer_draft = draft(
        conclusion_ids=["first", "second"],
        sections=[
            AnswerSection(
                heading="Combined view",
                content="The papers report one merged outcome.",
                citation_chunk_ids=["first", "second"],
            )
        ],
    )
    nodes, _, _ = make_nodes((first, second), evidence, answer_draft)
    state = answered_state(answer_draft)
    state.update(
        question=question,
        retrieval_hits=(first, second),
        judgment=evidence,
        evidence_level=EvidenceLevel.HIGH,
    )

    with pytest.raises(InvalidAgentOutput, match="separate paper viewpoints"):
        nodes.cite(state)


@pytest.mark.parametrize(
    "question",
    [
        "What is a consistent estimator?",
        "How can training remain consistent?",
        "Which papers use a consistent estimator?",
        "哪些论文使用一致估计量？",
    ],
)
def test_cite_does_not_treat_non_comparative_consistent_as_paper_conflict(
    question: str,
) -> None:
    nodes, _, _ = make_nodes()
    state = answered_state()
    state["question"] = question

    assert nodes.cite(state)["result"].status == "ANSWERED"


def test_cite_treats_conflict_wording_without_structured_views_as_ordinary() -> None:
    first, second = hit("first", 4001), hit("second", 4002)
    evidence = judgment(("first", SupportLabel.DIRECT), ("second", SupportLabel.DIRECT))
    answer_draft = draft(
        conclusion_ids=["first", "second"],
        sections=[
            AnswerSection(
                heading="Combined result",
                content="The papers study conflicting objectives.",
                citation_chunk_ids=["first", "second"],
            )
        ],
    )
    nodes, _, _ = make_nodes((first, second), evidence, answer_draft)
    state = answered_state(answer_draft)
    state.update(
        question="Which papers study conflicting objectives?",
        retrieval_hits=(first, second),
        judgment=evidence,
        evidence_level=EvidenceLevel.HIGH,
    )

    assert nodes.cite(state)["result"].status == "ANSWERED"


def test_cite_requires_structured_conflict_views_without_conflict_keywords() -> None:
    first, second = hit("first", 4001), hit("second", 4002)
    evidence = judgment(
        ("first", SupportLabel.DIRECT),
        ("second", SupportLabel.DIRECT),
        conflict_views=(("first",), ("second",)),
    )
    answer_draft = draft(
        conclusion_ids=["first", "second"],
        sections=[
            AnswerSection(
                heading="Combined result",
                content="The results are summarized together.",
                citation_chunk_ids=["first", "second"],
            )
        ],
    )
    nodes, _, _ = make_nodes((first, second), evidence, answer_draft)
    state = answered_state(answer_draft)
    state.update(
        question="Compare the results.",
        retrieval_hits=(first, second),
        judgment=evidence,
        evidence_level=EvidenceLevel.HIGH,
    )

    with pytest.raises(InvalidAgentOutput, match="separate paper viewpoints"):
        nodes.cite(state)


def test_cite_accepts_conflict_sections_with_extra_supported_chunks_from_same_papers() -> None:
    first = hit("first", 4001)
    first_context = hit("first-context", 4001)
    second = hit("second", 4002)
    second_context = hit("second-context", 4002)
    evidence = judgment(
        ("first", SupportLabel.DIRECT),
        ("first-context", SupportLabel.INDIRECT),
        ("second", SupportLabel.DIRECT),
        ("second-context", SupportLabel.INDIRECT),
        conflict_views=(("first",), ("second",)),
    )
    answer_draft = draft(
        conclusion_ids=["first", "second"],
        sections=[
            AnswerSection(
                heading="Paper A view",
                content="Paper A reports improvement with context.",
                citation_chunk_ids=["first", "first-context"],
            ),
            AnswerSection(
                heading="Paper B view",
                content="Paper B reports decline with context.",
                citation_chunk_ids=["second", "second-context"],
            ),
        ],
    )
    nodes, _, _ = make_nodes((first, first_context, second, second_context), evidence, answer_draft)
    state = answered_state(answer_draft)
    state.update(
        question="Compare the results.",
        retrieval_hits=(first, first_context, second, second_context),
        judgment=evidence,
        evidence_level=EvidenceLevel.HIGH,
    )

    assert nodes.cite(state)["result"].status == "ANSWERED"


def test_cite_rejects_evidence_only_conflict_with_duplicate_paper_sections() -> None:
    first, second = hit("first", 4001), hit("second", 4002)
    evidence = judgment(
        ("first", SupportLabel.DIRECT),
        ("second", SupportLabel.DIRECT),
        conflict_views=(("first",), ("second",)),
    )
    answer_draft = draft(
        conclusion=EVIDENCE_ONLY_CONCLUSION,
        conclusion_ids=["first", "second"],
        sections=[
            AnswerSection(heading="Evidence", content="Paper A.", citation_chunk_ids=["first"]),
            AnswerSection(heading="Quote", content="Paper A again.", citation_chunk_ids=["first"]),
        ],
        suggested_reading=[],
        unsupported_parts=[],
    )
    nodes, _, _ = make_nodes((first, second), evidence, answer_draft)
    state = answered_state(answer_draft)
    state.update(
        question="Compare the results.",
        answer_mode=AnswerMode.EVIDENCE_ONLY,
        retrieval_hits=(first, second),
        judgment=evidence,
        evidence_level=EvidenceLevel.HIGH,
    )

    with pytest.raises(InvalidAgentOutput, match="evidence-only structure"):
        nodes.cite(state)


@pytest.mark.parametrize(
    "sections",
    [
        [AnswerSection(heading="Combined view", content="The results differ.", citation_chunk_ids=["first", "second"])],
        [
            AnswerSection(heading="View A", content="The result improved.", citation_chunk_ids=["first"]),
            AnswerSection(heading="View A detail", content="The score changed.", citation_chunk_ids=["first"]),
        ],
    ],
)
def test_cite_rejects_conflict_question_without_two_distinct_paper_view_sections(
    sections: list[AnswerSection],
) -> None:
    first, second = hit("first", 4001), hit("second", 4002)
    evidence = judgment(
        ("first", SupportLabel.DIRECT),
        ("second", SupportLabel.DIRECT),
        conflict_views=(("first",), ("second",)),
    )
    answer_draft = draft(conclusion_ids=["first", "second"], sections=sections)
    nodes, _, _ = make_nodes((first, second), evidence, answer_draft)
    state = answered_state(answer_draft)
    state.update(
        question="Are these papers consistent?",
        retrieval_hits=(first, second),
        judgment=evidence,
        evidence_level=EvidenceLevel.HIGH,
    )

    with pytest.raises(InvalidAgentOutput, match="separate paper viewpoints"):
        nodes.cite(state)


def test_cite_rejects_uncited_experiment_design_dataset_section() -> None:
    nodes, _, _ = make_nodes()
    state = answered_state(
        draft(
            sections=[AnswerSection(heading="数据集", content="Use Dataset A.", citation_chunk_ids=[])]
        )
    )
    state["answer_mode"] = AnswerMode.EXPERIMENT_DESIGN

    with pytest.raises(InvalidAgentOutput, match="experiment recommendation requires citation"):
        nodes.cite(state)
