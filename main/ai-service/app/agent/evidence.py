from collections.abc import Sequence

from app.agent.models import (
    EvidenceJudgment,
    EvidenceLevel,
    InvalidAgentOutput,
    SupportLabel,
)
from app.embedding.models import SearchHit


def validate_decisions(
    hits: Sequence[SearchHit],
    decisions: EvidenceJudgment,
    *,
    require_complete: bool = False,
) -> None:
    hit_ids = {hit.chunk_id for hit in hits}
    decision_ids = [decision.chunk_id for decision in decisions.decisions]
    if len(decision_ids) != len(set(decision_ids)):
        raise InvalidAgentOutput("duplicate decision for chunk")
    unknown = set(decision_ids) - hit_ids
    if unknown:
        raise InvalidAgentOutput(f"unknown chunk ID: {sorted(unknown)[0]}")
    missing = hit_ids - set(decision_ids)
    if require_complete and missing:
        raise InvalidAgentOutput(f"missing decision for chunk: {sorted(missing)[0]}")

    conflict_views = decisions.conflict_views
    if len(conflict_views) == 1:
        raise InvalidAgentOutput("conflict views require at least two groups")
    if not conflict_views:
        return

    support_by_id = {decision.chunk_id: decision.support for decision in decisions.decisions}
    seen_groups: set[tuple[str, ...]] = set()
    seen_chunks: set[str] = set()
    view_papers: set[int] = set()
    by_id = {hit.chunk_id: hit for hit in hits}
    for view in conflict_views:
        chunk_ids = view.chunk_ids
        if len(chunk_ids) != len(set(chunk_ids)):
            raise InvalidAgentOutput("duplicate conflict view chunk")
        unknown_view_chunks = set(chunk_ids) - hit_ids
        if unknown_view_chunks:
            raise InvalidAgentOutput(
                f"unknown conflict chunk ID: {sorted(unknown_view_chunks)[0]}"
            )
        unsupported = [
            chunk_id
            for chunk_id in chunk_ids
            if support_by_id.get(chunk_id) not in {SupportLabel.DIRECT, SupportLabel.INDIRECT}
        ]
        if unsupported:
            raise InvalidAgentOutput(f"unsupported conflict chunk ID: {unsupported[0]}")
        paper_ids = {by_id[chunk_id].paper_id for chunk_id in chunk_ids}
        if len(paper_ids) != 1:
            raise InvalidAgentOutput("conflict view must contain chunks from exactly one paper")
        group = tuple(sorted(chunk_ids))
        if group in seen_groups or seen_chunks.intersection(chunk_ids):
            raise InvalidAgentOutput("duplicate conflict view")
        seen_groups.add(group)
        seen_chunks.update(chunk_ids)
        view_papers.update(paper_ids)
    if len(view_papers) < 2:
        raise InvalidAgentOutput("conflict views must refer to distinct papers")
    if len(view_papers) != len(conflict_views):
        raise InvalidAgentOutput("one conflict view per paper")


def evidence_level(
    hits: Sequence[SearchHit], decisions: EvidenceJudgment
) -> EvidenceLevel | None:
    by_id = {hit.chunk_id: hit for hit in hits}
    validate_decisions(hits, decisions)
    supported = [
        decision
        for decision in decisions.decisions
        if decision.support is not SupportLabel.IRRELEVANT
    ]
    direct = [decision for decision in supported if decision.support is SupportLabel.DIRECT]
    if not direct:
        return None
    direct_papers = {by_id[decision.chunk_id].paper_id for decision in direct}
    if len(direct) >= 2 and len(direct_papers) >= 2:
        return EvidenceLevel.HIGH
    if len(supported) >= 2:
        return EvidenceLevel.MEDIUM
    return EvidenceLevel.LOW
