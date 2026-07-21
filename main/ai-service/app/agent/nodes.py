import re
from typing import TypedDict

from app.agent.evidence import evidence_level, validate_decisions
from app.agent.models import (
    AgentCitation,
    AgentResult,
    AnswerDraft,
    AnswerMode,
    EvidenceJudgment,
    EvidenceLevel,
    InvalidAgentOutput,
    RetrievedPaper,
    RetrievalMapping,
    SupportLabel,
)
from app.agent.prompts import EVIDENCE_ONLY_CONCLUSION, INFERENCE_NOTICE
from app.agent.provider import LLMProvider
from app.embedding.models import SearchHit
from app.retrieval.service import RetrievalService

AGENT_RETRIEVAL_TOP_K = 8


class AgentState(TypedDict, total=False):
    session_id: int
    knowledge_base_id: int
    question: str
    answer_mode: AnswerMode
    retrieval_hits: tuple[SearchHit, ...]
    judgment: EvidenceJudgment
    evidence_level: EvidenceLevel | None
    draft: AnswerDraft
    result: AgentResult


class AgentNodes:
    def __init__(self, retrieval: RetrievalService, provider: LLMProvider) -> None:
        self._retrieval = retrieval
        self._provider = provider

    def retrieve(self, state: AgentState) -> dict:
        hits = self._retrieval.search(
            state["knowledge_base_id"], state["question"], top_k=AGENT_RETRIEVAL_TOP_K
        )
        return {"retrieval_hits": tuple(hits)}

    def judge(self, state: AgentState) -> dict:
        hits = state["retrieval_hits"]
        judgment = self._provider.judge(state["question"], hits)
        validate_decisions(hits, judgment, require_complete=True)
        return {
            "judgment": judgment,
            "evidence_level": evidence_level(hits, judgment),
        }

    def answer(self, state: AgentState) -> dict:
        level = state["evidence_level"]
        if level is None:
            raise InvalidAgentOutput("answer requires direct evidence")
        supported_ids = {
            decision.chunk_id
            for decision in state["judgment"].decisions
            if decision.support is not SupportLabel.IRRELEVANT
        }
        supported_hits = tuple(
            hit for hit in state["retrieval_hits"] if hit.chunk_id in supported_ids
        )
        draft = self._provider.answer(
            state["question"], state["answer_mode"], level, supported_hits
        )
        return {"draft": draft}

    def refuse(self, state: AgentState) -> dict:
        return {
            "result": AgentResult(
                status="REFUSED",
                error_code="QA_EVIDENCE_NOT_FOUND",
                answer="当前个人知识库没有足够证据支持该问题。",
                uncertainty="无法基于当前知识库形成可靠结论。",
                missing_evidence=["与问题直接相关的实验或方法论文"],
                suggested_paper_directions=["补充包含相关任务与实验设置的论文"],
                retrieved_papers=_retrieved_papers(state["retrieval_hits"]),
                retrieval_chunk_ids=[hit.chunk_id for hit in state["retrieval_hits"]],
                retrieval_mappings=_retrieval_mappings(state["retrieval_hits"]),
            )
        }

    def cite(self, state: AgentState) -> dict:
        draft = state["draft"]
        if not draft.conclusion_citation_chunk_ids:
            raise InvalidAgentOutput("conclusion requires citation")
        if draft.contains_inference != (INFERENCE_NOTICE in _draft_text(draft)):
            raise InvalidAgentOutput("inference flag and inference notice must agree")

        hits_by_id = {hit.chunk_id: hit for hit in state["retrieval_hits"]}
        support_by_id = {
            decision.chunk_id: decision.support for decision in state["judgment"].decisions
        }
        citation_ids = _citation_ids(draft)
        for chunk_id in citation_ids:
            if chunk_id not in hits_by_id:
                raise InvalidAgentOutput(f"unknown citation chunk ID: {chunk_id}")
            if support_by_id.get(chunk_id) not in {
                SupportLabel.DIRECT,
                SupportLabel.INDIRECT,
            }:
                raise InvalidAgentOutput(f"unsupported citation chunk ID: {chunk_id}")
        _validate_mode_contract(state, draft, hits_by_id)

        labels = {chunk_id: f"C{index}" for index, chunk_id in enumerate(citation_ids, 1)}
        citations = [
            _citation(labels[chunk_id], hits_by_id[chunk_id], _support_claim(draft, chunk_id))
            for chunk_id in citation_ids
        ]
        return {
            "result": AgentResult(
                status="ANSWERED",
                answer=_render_answer(draft, labels),
                citations=citations,
                evidence_level=state["evidence_level"],
                retrieved_papers=_retrieved_papers(state["retrieval_hits"]),
                uncertainty=draft.uncertainty,
                retrieval_chunk_ids=[hit.chunk_id for hit in state["retrieval_hits"]],
                retrieval_mappings=_retrieval_mappings(state["retrieval_hits"]),
            )
        }


def _citation_ids(draft: AnswerDraft) -> list[str]:
    ordered = [
        *draft.conclusion_citation_chunk_ids,
        *(chunk_id for section in draft.sections for chunk_id in section.citation_chunk_ids),
    ]
    return list(dict.fromkeys(ordered))


def _draft_text(draft: AnswerDraft) -> str:
    return "\n".join([draft.conclusion, *(section.content for section in draft.sections)])


def _validate_mode_contract(
    state: AgentState, draft: AnswerDraft, hits_by_id: dict[str, SearchHit]
) -> None:
    mode = state["answer_mode"]
    if mode is AnswerMode.TABLE_COMPARE and not any(
        section.citation_chunk_ids and _has_markdown_table(section.content)
        for section in draft.sections
    ):
        raise InvalidAgentOutput("table_compare requires a cited Markdown table")
    if mode is AnswerMode.EXPERIMENT_DESIGN:
        required = (
            ("Baseline", ("baseline", "基线")),
            ("Dataset", ("dataset", "数据集")),
            ("Ablation", ("ablation", "消融")),
        )
        if any(
            section.content.strip() and not section.citation_chunk_ids
            for section in draft.sections
        ) or any(not _has_cited_section(draft, aliases) for _, aliases in required):
            raise InvalidAgentOutput(
                "experiment recommendation requires citation: non-empty Baseline, Dataset, and Ablation sections are required"
            )
    if mode is AnswerMode.REVIEW and not _has_cited_section(
        draft, ("technical route", "route", "技术路线", "路线")
    ):
        raise InvalidAgentOutput("review requires a cited technical route section")
    if mode is AnswerMode.EVIDENCE_ONLY and (
        draft.conclusion != EVIDENCE_ONLY_CONCLUSION
        or draft.suggested_reading
        or not draft.sections
        or any(
            not section.content.strip()
            or not section.citation_chunk_ids
            or not _heading_contains(
                section.heading,
                ("evidence", "source excerpt", "quote", "证据", "原文片段"),
            )
            for section in draft.sections
        )
    ):
        raise InvalidAgentOutput("invalid evidence-only structure")
    if _is_conflict_question(state["question"]):
        cited_view_papers: set[int] = set()
        for section in draft.sections:
            if not section.content.strip() or not section.citation_chunk_ids:
                continue
            paper_ids = {
                hits_by_id[chunk_id].paper_id for chunk_id in section.citation_chunk_ids
            }
            if len(paper_ids) == 1:
                cited_view_papers.update(paper_ids)
        if len(cited_view_papers) < 2:
            raise InvalidAgentOutput(
                "conflict questions require separate paper viewpoints with their own citations"
            )


def _has_cited_section(draft: AnswerDraft, aliases: tuple[str, ...]) -> bool:
    return any(
        _heading_contains(section.heading, aliases)
        and bool(section.content.strip())
        and bool(section.citation_chunk_ids)
        for section in draft.sections
    )


def _heading_contains(heading: str, aliases: tuple[str, ...]) -> bool:
    normalized = heading.casefold()
    return any(alias in normalized for alias in aliases)


def _has_markdown_table(content: str) -> bool:
    lines = [line.strip() for line in content.splitlines() if line.strip()]
    for index in range(len(lines) - 2):
        header, delimiter, row = lines[index : index + 3]
        header_cells = _table_cells(header)
        delimiter_cells = _table_cells(delimiter)
        row_cells = _table_cells(row)
        if (
            len(header_cells) >= 2
            and len(header_cells) == len(delimiter_cells)
            and len(header_cells) == len(row_cells)
            and all(header_cells)
            and any(row_cells)
            and all(re.fullmatch(r":?-{3,}:?", cell) for cell in delimiter_cells)
        ):
            return True
    return False


def _table_cells(line: str) -> list[str]:
    return [cell.strip() for cell in line.strip().strip("|").split("|")]


def _is_conflict_question(question: str) -> bool:
    normalized = question.casefold()
    return any(
        marker in normalized
        for marker in (
            "冲突",
            "矛盾",
            "是否一致",
            "一致吗",
            "conflict",
            "consistent",
            "contradict",
        )
    )


def _support_claim(draft: AnswerDraft, chunk_id: str) -> str:
    if chunk_id in draft.conclusion_citation_chunk_ids:
        return draft.conclusion
    return next(
        section.content for section in draft.sections if chunk_id in section.citation_chunk_ids
    )


def _citation(label: str, hit: SearchHit, support_claim: str) -> AgentCitation:
    return AgentCitation(
        label=label,
        chunk_id=hit.chunk_id,
        paper_id=hit.paper_id,
        paragraph_id=hit.paragraph_id,
        page_no=hit.page_no,
        quote_text=hit.text,
        support_claim=support_claim,
    )


def _retrieved_papers(hits: tuple[SearchHit, ...]) -> list[RetrievedPaper]:
    best_by_paper: dict[int, float] = {}
    for hit in hits:
        best_by_paper[hit.paper_id] = max(hit.score, best_by_paper.get(hit.paper_id, hit.score))
    return [
        RetrievedPaper(paper_id=paper_id, score=score)
        for paper_id, score in sorted(
            best_by_paper.items(), key=lambda item: item[1], reverse=True
        )[:5]
    ]


def _retrieval_mappings(hits: tuple[SearchHit, ...]) -> list[RetrievalMapping]:
    return [
        RetrievalMapping(
            chunk_id=hit.chunk_id,
            paper_id=hit.paper_id,
            paragraph_ids=list(hit.paragraph_ids),
        )
        for hit in hits
    ]


def _render_answer(draft: AnswerDraft, labels: dict[str, str]) -> str:
    conclusion = _with_labels(draft.conclusion, draft.conclusion_citation_chunk_ids, labels)
    evidence = "\n\n".join(
        f"### {section.heading}\n{_with_labels(section.content, section.citation_chunk_ids, labels)}"
        for section in draft.sections
    ) or "未提供额外依据。"
    sources = "\n".join(
        f"- [{label}]" for label in labels.values()
    ) or "- 无"
    reading = _markdown_list(draft.suggested_reading)
    unsupported = _markdown_list(draft.unsupported_parts)
    return "\n\n".join(
        [
            f"## 结论\n{conclusion}",
            f"## 依据\n{evidence}",
            f"## 引用来源\n{sources}",
            f"## 建议补充阅读\n{reading}",
            f"## 未找到证据的部分\n{unsupported}",
        ]
    )


def _with_labels(content: str, chunk_ids: list[str], labels: dict[str, str]) -> str:
    suffix = " ".join(f"[{labels[chunk_id]}]" for chunk_id in chunk_ids)
    return f"{content} {suffix}".rstrip()


def _markdown_list(items: list[str]) -> str:
    return "\n".join(f"- {item}" for item in items) or "- 无"
