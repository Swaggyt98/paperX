import pytest

from app.agent.evidence import evidence_level, validate_decisions
from app.agent.models import (
    EvidenceDecision,
    EvidenceJudgment,
    EvidenceLevel,
    InvalidAgentOutput,
    SupportLabel,
)
from app.embedding.models import SearchHit


def hit(chunk_id: str, paper_id: int) -> SearchHit:
    return SearchHit(chunk_id, f"text for {chunk_id}", 0.8, paper_id, 7001, (7001,), 3)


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


@pytest.mark.parametrize(
    ("hits", "supports", "expected"),
    [
        (
            (hit("c1", 4001), hit("c2", 4002)),
            (SupportLabel.DIRECT, SupportLabel.DIRECT),
            EvidenceLevel.HIGH,
        ),
        (
            (hit("c1", 4001), hit("c2", 4001)),
            (SupportLabel.DIRECT, SupportLabel.INDIRECT),
            EvidenceLevel.MEDIUM,
        ),
        (
            (hit("c1", 4001), hit("c2", 4001)),
            (SupportLabel.DIRECT, SupportLabel.DIRECT),
            EvidenceLevel.MEDIUM,
        ),
        (
            (hit("c1", 4001), hit("c2", 4002)),
            (SupportLabel.DIRECT, SupportLabel.IRRELEVANT),
            EvidenceLevel.LOW,
        ),
        ((hit("c1", 4001),), (SupportLabel.DIRECT,), EvidenceLevel.LOW),
        ((hit("c1", 4001),), (SupportLabel.INDIRECT,), None),
        ((hit("c1", 4001),), (SupportLabel.IRRELEVANT,), None),
    ],
)
def test_evidence_level_uses_deterministic_support_and_paper_counts(
    hits: tuple[SearchHit, ...],
    supports: tuple[SupportLabel, ...],
    expected: EvidenceLevel | None,
) -> None:
    judgment = EvidenceJudgment(
        decisions=[
            EvidenceDecision(chunk_id=search_hit.chunk_id, support=support)
            for search_hit, support in zip(hits, supports, strict=True)
        ]
    )

    assert evidence_level(hits, judgment) is expected


def test_validate_decisions_rejects_unknown_chunk_id() -> None:
    hits = (hit("c1", 4001),)
    judgment = EvidenceJudgment(
        decisions=[EvidenceDecision(chunk_id="invented", support=SupportLabel.DIRECT)]
    )

    with pytest.raises(InvalidAgentOutput, match="unknown chunk"):
        validate_decisions(hits, judgment)


def test_validate_decisions_rejects_duplicate_chunk_id() -> None:
    hits = (hit("c1", 4001),)
    judgment = EvidenceJudgment(
        decisions=[
            EvidenceDecision(chunk_id="c1", support=SupportLabel.DIRECT),
            EvidenceDecision(chunk_id="c1", support=SupportLabel.INDIRECT),
        ]
    )

    with pytest.raises(InvalidAgentOutput, match="duplicate decision"):
        validate_decisions(hits, judgment)


def test_validate_decisions_only_requires_all_hits_when_completeness_is_claimed() -> None:
    hits = (hit("c1", 4001), hit("c2", 4002))
    partial = EvidenceJudgment(
        decisions=[EvidenceDecision(chunk_id="c1", support=SupportLabel.DIRECT)]
    )

    validate_decisions(hits, partial)
    with pytest.raises(InvalidAgentOutput, match="missing decision"):
        validate_decisions(hits, partial, require_complete=True)


@pytest.mark.parametrize(
    ("hits", "evidence", "message"),
    [
        (
            (hit("c1", 4001),),
            judgment(("c1", SupportLabel.DIRECT), conflict_views=(("c1",),)),
            "at least two",
        ),
        (
            (hit("c1", 4001),),
            judgment(("c1", SupportLabel.DIRECT), conflict_views=(("unknown",), ("c1",))),
            "unknown conflict chunk",
        ),
        (
            (hit("c1", 4001), hit("c2", 4002)),
            judgment(
                ("c1", SupportLabel.DIRECT),
                ("c2", SupportLabel.IRRELEVANT),
                conflict_views=(("c1",), ("c2",)),
            ),
            "unsupported conflict chunk",
        ),
        (
            (hit("c1", 4001), hit("c2", 4002)),
            judgment(
                ("c1", SupportLabel.DIRECT),
                ("c2", SupportLabel.DIRECT),
                conflict_views=(("c1", "c2"), ("c1",)),
            ),
            "exactly one paper",
        ),
        (
            (hit("c1", 4001), hit("c2", 4002)),
            judgment(
                ("c1", SupportLabel.DIRECT),
                ("c2", SupportLabel.DIRECT),
                conflict_views=(("c1",), ("c1",)),
            ),
            "duplicate conflict view",
        ),
        (
            (hit("c1", 4001), hit("c2", 4001)),
            judgment(
                ("c1", SupportLabel.DIRECT),
                ("c2", SupportLabel.DIRECT),
                conflict_views=(("c1",), ("c2",)),
            ),
            "distinct papers",
        ),
        (
            (hit("c1", 4001), hit("c2", 4001), hit("c3", 4002)),
            judgment(
                ("c1", SupportLabel.DIRECT),
                ("c2", SupportLabel.DIRECT),
                ("c3", SupportLabel.DIRECT),
                conflict_views=(("c1",), ("c2",), ("c3",)),
            ),
            "one conflict view per paper",
        ),
    ],
)
def test_validate_decisions_rejects_invalid_conflict_views(
    hits: tuple[SearchHit, ...], evidence: EvidenceJudgment, message: str
) -> None:
    with pytest.raises(InvalidAgentOutput, match=message):
        validate_decisions(hits, evidence)
