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


def judgment(*decisions: tuple[str, SupportLabel]) -> EvidenceJudgment:
    return EvidenceJudgment(
        decisions=[EvidenceDecision(chunk_id=chunk_id, support=support) for chunk_id, support in decisions]
    )


def draft(
    *,
    conclusion_ids: list[str] | None = None,
    sections: list[AnswerSection] | None = None,
    conclusion: str = "Dataset A was used.",
    contains_inference: bool = False,
) -> AnswerDraft:
    chunk_ids = conclusion_ids if conclusion_ids is not None else ["paper-4001-v1-chunk-0"]
    return AnswerDraft(
        conclusion=conclusion,
        conclusion_citation_chunk_ids=chunk_ids,
        sections=sections
        if sections is not None
        else [AnswerSection(heading="实验", content="Dataset A.", citation_chunk_ids=chunk_ids)],
        suggested_reading=["Read the experiment section."],
        unsupported_parts=["No cross-dataset comparison was found."],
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
        self.answer_calls: list[tuple[str, AnswerMode, EvidenceLevel, tuple[SearchHit, ...]]] = []

    def judge(self, question: str, hits: tuple[SearchHit, ...]) -> EvidenceJudgment:
        self.judge_calls.append((question, hits))
        return self.evidence

    def answer(
        self,
        question: str,
        mode: AnswerMode,
        evidence_level: EvidenceLevel,
        hits: tuple[SearchHit, ...],
    ) -> AnswerDraft:
        self.answer_calls.append((question, mode, evidence_level, hits))
        return self.answer_draft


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


def test_judge_requires_a_decision_for_every_retrieved_hit() -> None:
    first, second = hit("first"), hit("second")
    nodes, _, _ = make_nodes(
        hits=(first, second),
        evidence=judgment(("first", SupportLabel.DIRECT)),
    )

    with pytest.raises(InvalidAgentOutput, match="missing decision"):
        nodes.judge({"question": "What dataset?", "retrieval_hits": (first, second)})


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
        ("What dataset?", mode, EvidenceLevel.MEDIUM, (direct, indirect))
    ]
    assert update == {"draft": provider.answer_draft}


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
