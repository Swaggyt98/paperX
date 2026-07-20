from typing import Literal

from langgraph.graph import END, START, StateGraph
from langgraph.graph.state import CompiledStateGraph

from app.agent.models import AgentResult, AnswerMode
from app.agent.nodes import AgentNodes, AgentState


def route_after_judge(state: AgentState) -> Literal["answer", "refuse"]:
    return "answer" if state["evidence_level"] is not None else "refuse"


def build_agent_graph(nodes: AgentNodes) -> CompiledStateGraph:
    builder = StateGraph(AgentState)
    builder.add_node("retrieve", nodes.retrieve)
    builder.add_node("judge", nodes.judge)
    builder.add_node("answer", nodes.answer)
    builder.add_node("refuse", nodes.refuse)
    builder.add_node("cite", nodes.cite)
    builder.add_edge(START, "retrieve")
    builder.add_edge("retrieve", "judge")
    builder.add_conditional_edges(
        "judge", route_after_judge, {"answer": "answer", "refuse": "refuse"}
    )
    builder.add_edge("answer", "cite")
    builder.add_edge("cite", END)
    builder.add_edge("refuse", END)
    return builder.compile()


class AgentWorkflow:
    def __init__(self, graph: CompiledStateGraph) -> None:
        self.graph = graph

    def invoke(
        self,
        session_id: int,
        knowledge_base_id: int,
        question: str,
        answer_mode: AnswerMode,
    ) -> AgentResult:
        final_state = self.graph.invoke(
            {
                "session_id": session_id,
                "knowledge_base_id": knowledge_base_id,
                "question": question,
                "answer_mode": answer_mode,
            }
        )
        return final_state["result"]
