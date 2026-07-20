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
