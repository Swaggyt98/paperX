import logging
import re
from typing import TypedDict

from app.agent.evidence import evidence_level, validate_decisions
from app.agent.models import (
    AgentCitation,
    AgentResult,
    AnswerDraft,
    AnswerMode,
    AnswerSection,
    EvidenceJudgment,
    EvidenceLevel,
    InvalidAgentOutput,
    RetrievedPaper,
    RetrievalMapping,
    ReviewBucket,
    SupportLabel,
)
from app.agent.prompts import EVIDENCE_ONLY_CONCLUSION, INFERENCE_NOTICE
from app.agent.provider import LLMProvider
from app.embedding.models import SearchHit
from app.retrieval.service import RetrievalService

AGENT_RETRIEVAL_TOP_K = 8
EVIDENCE_ONLY_HEADINGS = {
    "evidence",
    "source excerpt",
    "quote",
    "证据",
    "原文片段",
}
logger = logging.getLogger(__name__)


class AgentState(TypedDict, total=False):
    session_id: int
    knowledge_base_id: int
    question: str
    answer_mode: AnswerMode
    retrieval_hits: tuple[SearchHit, ...]
    judgment: EvidenceJudgment
    evidence_level: EvidenceLevel | None
    draft: AnswerDraft
    answer_attempts: int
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
        for attempt in range(2):
            try:
                judgment = self._provider.judge(state["question"], hits)
                validate_decisions(hits, judgment, require_complete=True)
            except InvalidAgentOutput as exc:
                if attempt == 1:
                    raise
                _log_retry("judge", state, type(exc).__name__)
                continue
            level = evidence_level(hits, judgment)
            if level is not None or attempt == 1:
                return {"judgment": judgment, "evidence_level": level}
            _log_retry("judge", state, "NoDirectEvidence")
        raise AssertionError("unreachable")

    def answer(self, state: AgentState) -> dict:
        level = state["evidence_level"]
        if level is None:
            raise InvalidAgentOutput("answer requires direct evidence")
        for attempt in range(1, 3):
            try:
                draft = self._request_answer(state, level)
                return {"draft": draft, "answer_attempts": attempt}
            except InvalidAgentOutput as exc:
                if attempt == 2:
                    raise
                _log_retry("answer", state, type(exc).__name__)
        raise AssertionError("unreachable")

    def _request_answer(
        self, state: AgentState, level: EvidenceLevel
    ) -> AnswerDraft:
        supported_ids = {
            decision.chunk_id
            for decision in state["judgment"].decisions
            if decision.support is not SupportLabel.IRRELEVANT
        }
        supported_hits = tuple(
            hit for hit in state["retrieval_hits"] if hit.chunk_id in supported_ids
        )
        return self._provider.answer(
            state["question"],
            state["answer_mode"],
            level,
            supported_hits,
            tuple(state["judgment"].conflict_views),
        )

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
        try:
            return self._cite_once(state)
        except InvalidAgentOutput as exc:
            level = state["evidence_level"]
            if state.get("answer_attempts") != 1 or level is None:
                raise
            _log_retry("cite", state, type(exc).__name__)
            retry_state = dict(state)
            retry_state["draft"] = self._request_answer(state, level)
            retry_state["answer_attempts"] = 2
            return self._cite_once(retry_state)

    def _cite_once(self, state: AgentState) -> dict:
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
                review_buckets=_review_buckets(state, draft, hits_by_id),
            )
        }


def _log_retry(stage: str, state: AgentState, error_type: str) -> None:
    logger.warning(
        "qa_agent_retry stage=%s session_id=%s error_type=%s",
        stage,
        state.get("session_id"),
        error_type,
    )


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
    conflict_views = tuple(state["judgment"].conflict_views)
    conflict_papers_by_chunk = _conflict_papers_by_chunk(conflict_views, hits_by_id)
    conflict_papers = set(conflict_papers_by_chunk.values())
    has_conflict_views = bool(conflict_views)
    if mode is AnswerMode.TABLE_COMPARE and not any(
        section.citation_chunk_ids and _has_markdown_table(section.content)
        for section in draft.sections
    ):
        raise InvalidAgentOutput("table_compare requires a cited Markdown table")
    if mode is AnswerMode.EXPERIMENT_DESIGN:
        required_aliases = (
            ("baseline", "基线"),
            ("dataset", "数据集"),
            ("ablation", "消融"),
        )
        matched_indices: set[int] = set()
        for aliases in required_aliases:
            match = next(
                (
                    index
                    for index, section in enumerate(draft.sections)
                    if index not in matched_indices
                    and _heading_contains(section.heading, aliases)
                    and section.content.strip()
                    and section.citation_chunk_ids
                ),
                None,
            )
            if match is None:
                break
            matched_indices.add(match)
        if len(matched_indices) != len(required_aliases) or any(
            section.content.strip() and not section.citation_chunk_ids
            for section in draft.sections
        ):
            raise InvalidAgentOutput(
                "experiment recommendation requires citation: Baseline, Dataset, and Ablation must be three distinct sections, each non-empty and cited"
            )
    if mode is AnswerMode.REVIEW and not _has_cited_section(
        draft, ("technical route", "route", "技术路线", "路线")
    ):
        raise InvalidAgentOutput("review requires a cited technical route section")
    if mode is AnswerMode.EVIDENCE_ONLY:
        valid_sections = all(
            section.content.strip()
            and section.citation_chunk_ids
            and _normalized_heading(section.heading) in EVIDENCE_ONLY_HEADINGS
            for section in draft.sections
        )
        valid_section_count = (
            len(draft.sections) == len(conflict_views)
            if has_conflict_views
            else len(draft.sections) == 1
        )
        section_papers = [
            _single_section_paper(section, hits_by_id)
            for section in draft.sections
        ]
        exact_conflict_sections = not has_conflict_views or (
            all(paper_id is not None for paper_id in section_papers)
            and set(section_papers) == conflict_papers
            and len(section_papers) == len(set(section_papers))
            and all(
                _section_uses_only_conflict_chunks(
                    section, conflict_papers_by_chunk, hits_by_id
                )
                for section in draft.sections
            )
        )
        if (
            draft.conclusion != EVIDENCE_ONLY_CONCLUSION
            or draft.suggested_reading
            or draft.unsupported_parts
            or not valid_section_count
            or not valid_sections
            or not exact_conflict_sections
        ):
            raise InvalidAgentOutput("invalid evidence-only structure")
    if has_conflict_views:
        cited_view_papers: set[int] = set()
        for section in draft.sections:
            if not section.content.strip() or not section.citation_chunk_ids:
                continue
            paper_id = _single_section_paper(section, hits_by_id)
            if paper_id in conflict_papers:
                cited_view_papers.add(paper_id)
        if not conflict_papers.issubset(cited_view_papers):
            raise InvalidAgentOutput(
                "structured conflict views require separate paper viewpoints with their own citations"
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


def _normalized_heading(heading: str) -> str:
    return " ".join(heading.casefold().split())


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
    content = line.strip()
    if content.startswith("|"):
        content = content[1:]
    if content.endswith("|") and not _is_escaped_pipe(content, len(content) - 1):
        content = content[:-1]
    cells: list[str] = []
    start = 0
    for index, char in enumerate(content):
        if char == "|" and not _is_escaped_pipe(content, index):
            cells.append(content[start:index].strip())
            start = index + 1
    cells.append(content[start:].strip())
    return cells


def _is_escaped_pipe(content: str, pipe_index: int) -> bool:
    slash_count = 0
    index = pipe_index - 1
    while index >= 0 and content[index] == "\\":
        slash_count += 1
        index -= 1
    return slash_count % 2 == 1


def _conflict_papers_by_chunk(
    conflict_views: tuple[object, ...], hits_by_id: dict[str, SearchHit]
) -> dict[str, int]:
    papers: dict[str, int] = {}
    for view in conflict_views:
        for chunk_id in view.chunk_ids:
            papers[chunk_id] = hits_by_id[chunk_id].paper_id
    return papers


def _single_section_paper(
    section: AnswerSection, hits_by_id: dict[str, SearchHit]
) -> int | None:
    paper_ids = {hits_by_id[chunk_id].paper_id for chunk_id in section.citation_chunk_ids}
    if len(paper_ids) != 1:
        return None
    return next(iter(paper_ids))


def _section_uses_only_conflict_chunks(
    section: AnswerSection,
    conflict_papers_by_chunk: dict[str, int],
    hits_by_id: dict[str, SearchHit],
) -> bool:
    section_paper = _single_section_paper(section, hits_by_id)
    if section_paper is None:
        return False
    return all(
        conflict_papers_by_chunk.get(chunk_id) == section_paper
        for chunk_id in section.citation_chunk_ids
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


def _review_buckets(
    state: AgentState,
    draft: AnswerDraft,
    hits_by_id: dict[str, SearchHit],
) -> list[ReviewBucket]:
    if state["answer_mode"] is not AnswerMode.REVIEW:
        return []
    buckets: list[ReviewBucket] = []
    for section in draft.sections:
        chunk_ids = list(dict.fromkeys(section.citation_chunk_ids))
        if not section.content.strip() or not chunk_ids:
            continue
        paper_ids = list(dict.fromkeys(hits_by_id[chunk_id].paper_id for chunk_id in chunk_ids))
        buckets.append(
            ReviewBucket(
                bucket_type=_review_bucket_type(section.heading),
                label=section.heading.strip(),
                summary=section.content.strip(),
                chunk_ids=chunk_ids,
                paper_ids=paper_ids,
            )
        )
    return buckets


def _review_bucket_type(heading: str) -> str:
    normalized = heading.casefold()
    if any(token in normalized for token in ("method", "route", "technical", "方法", "路线")):
        return "method"
    if any(token in normalized for token in ("dataset", "data", "数据")):
        return "dataset"
    if any(token in normalized for token in ("conclusion", "result", "finding", "结论", "结果")):
        return "conclusion"
    if any(token in normalized for token in ("limitation", "weakness", "局限", "不足")):
        return "limitation"
    if any(token in normalized for token in ("background", "背景")):
        return "background"
    return "topic"


def _render_answer(draft: AnswerDraft, labels: dict[str, str]) -> str:
    conclusion = _with_labels(draft.conclusion, draft.conclusion_citation_chunk_ids, labels)
    evidence = "\n\n".join(
        f"### {section.heading}\n{_render_section(section, labels)}"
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
    suffix = _label_text(chunk_ids, labels)
    return f"{content} {suffix}".rstrip()


def _render_section(section: AnswerSection, labels: dict[str, str]) -> str:
    if section.citation_chunk_ids and _has_markdown_table(section.content):
        return f"{section.content}\n\n{_label_text(section.citation_chunk_ids, labels)}"
    return _with_labels(section.content, section.citation_chunk_ids, labels)


def _label_text(chunk_ids: list[str], labels: dict[str, str]) -> str:
    return " ".join(f"[{labels[chunk_id]}]" for chunk_id in chunk_ids)


def _markdown_list(items: list[str]) -> str:
    return "\n".join(f"- {item}" for item in items) or "- 无"
