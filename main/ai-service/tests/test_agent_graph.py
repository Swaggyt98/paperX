import pytest

from app.agent.graph import AgentWorkflow, build_agent_graph
from app.agent.models import (
    AnswerDraft,
    AnswerMode,
    AnswerSection,
    EvidenceDecision,
    EvidenceJudgment,
    SupportLabel,
)
from app.agent.nodes import AgentNodes
from app.embedding.models import SearchHit


CHUNK_ID = "paper-4001-v1-chunk-0"
HIT = SearchHit(CHUNK_ID, "Dataset A supports the conclusion.", 0.82, 4001, 7001, (7001,), 3)


class FakeRetrieval:
    def __init__(self, hits: tuple[SearchHit, ...]) -> None:
        self.hits = hits

    def search(self, knowledge_base_id: int, query: str, top_k: int) -> list[SearchHit]:
        return list(self.hits)


class FakeProvider:
    def __init__(self, support: SupportLabel) -> None:
        self.support = support
        self.answer_called = False

    def judge(self, question: str, hits: tuple[SearchHit, ...]) -> EvidenceJudgment:
        return EvidenceJudgment(
            decisions=[EvidenceDecision(chunk_id=search_hit.chunk_id, support=self.support) for search_hit in hits]
        )

    def answer(self, question, mode, evidence_level, hits, conflict_views=()) -> AnswerDraft:
        self.answer_called = True
        return AnswerDraft(
            conclusion="Dataset A was used.",
            conclusion_citation_chunk_ids=[CHUNK_ID],
            sections=[
                AnswerSection(
                    heading="实验设置",
                    content="The paper reports Dataset A.",
                    citation_chunk_ids=[CHUNK_ID],
                )
            ],
            suggested_reading=["Read the experiment section."],
            unsupported_parts=["No second dataset was found."],
            uncertainty="Only one paper supports this answer.",
            contains_inference=False,
        )


def workflow(support: SupportLabel) -> tuple[AgentWorkflow, FakeProvider]:
    provider = FakeProvider(support)
    nodes = AgentNodes(FakeRetrieval((HIT,)), provider)
    return AgentWorkflow(build_agent_graph(nodes)), provider


def test_compiled_graph_contains_fixed_nodes_and_no_checkpointer() -> None:
    agent, _ = workflow(SupportLabel.DIRECT)
    graph = agent.graph.get_graph()

    assert set(graph.nodes) == {
        "__start__",
        "retrieve",
        "judge",
        "answer",
        "refuse",
        "cite",
        "__end__",
    }
    assert {(edge.source, edge.target, edge.conditional) for edge in graph.edges} == {
        ("__start__", "retrieve", False),
        ("retrieve", "judge", False),
        ("judge", "answer", True),
        ("judge", "refuse", True),
        ("answer", "cite", False),
        ("cite", "__end__", False),
        ("refuse", "__end__", False),
    }
    assert agent.graph.checkpointer is None


def test_workflow_routes_direct_evidence_through_answer_and_cite() -> None:
    agent, provider = workflow(SupportLabel.DIRECT)

    answered = agent.invoke(6101, 3001, "What dataset?", AnswerMode.CONCISE)

    assert answered.status == "ANSWERED"
    assert answered.citations[0].chunk_id == CHUNK_ID
    assert provider.answer_called is True


@pytest.mark.parametrize("support", [SupportLabel.INDIRECT, SupportLabel.IRRELEVANT])
def test_workflow_routes_without_direct_evidence_to_refusal(support: SupportLabel) -> None:
    agent, provider = workflow(support)

    refused = agent.invoke(6101, 3001, "Unknown topic", AnswerMode.CONCISE)

    assert refused.status == "REFUSED"
    assert refused.error_code == "QA_EVIDENCE_NOT_FOUND"
    assert refused.citations == []
    assert [(paper.paper_id, paper.score) for paper in refused.retrieved_papers] == [
        (4001, 0.82)
    ]
    assert provider.answer_called is False
