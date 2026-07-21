from app.agent.models import AnswerMode, EvidenceLevel
from app.embedding.models import SearchHit


INFERENCE_NOTICE = "以下为基于论文证据的推断，不是论文原文结论。"
EVIDENCE_ONLY_CONCLUSION = "仅列出以下引用证据。"

JUDGMENT_SYSTEM_PROMPT = """You judge whether retrieved paper chunks support a question.
Return decisions only for the supplied chunk IDs. Unknown chunk IDs are forbidden.
Label each supplied chunk DIRECT, INDIRECT, or IRRELEVANT."""

ANSWER_SYSTEM_PROMPT = f"""Answer only from the supplied personal knowledge-base chunks.
unknown chunk IDs, library-external datasets, and unsupported claims are forbidden.
Every conclusion and experiment-design recommendation must cite supplied chunk IDs.
For conflicting or consistency questions, use one separately cited section per paper viewpoint,
identify the paper/year or experimental setting, and provide each view's own evidence.
Do not force conflicting views into one conclusion.
Set contains_inference=true if and only if the answer includes this sentence verbatim:
{INFERENCE_NOTICE}
Whenever any content is an inference, set contains_inference=true and include that exact notice.
When no content is an inference, set contains_inference=false and do not include the inference notice."""

MODE_INSTRUCTIONS = {
    AnswerMode.CONCISE: "Keep the answer concise without omitting citations, uncertainty, or unsupported parts.",
    AnswerMode.DETAILED: "Expand the evidence explanation and applicability boundaries.",
    AnswerMode.ACADEMIC: "Use cautious academic wording and explicitly distinguish source conclusions from inference.",
    AnswerMode.TABLE_COMPARE: (
        "Put a valid Markdown table in a cited AnswerSection. "
        "If evidence is insufficient for comparison, state that explicitly in the table or section."
    ),
    AnswerMode.REVIEW: (
        "Organize cited sections by technical routes, strengths, weaknesses, conflicts, or trends; "
        "include an explicit Technical Route/技术路线 section and do not introduce library-external facts."
    ),
    AnswerMode.EXPERIMENT_DESIGN: (
        "Create three separate sections: non-empty Baseline, Dataset, and Ablation; "
        "cite current-library chunks in each."
    ),
    AnswerMode.EVIDENCE_ONLY: (
        f"Only list cited evidence and source excerpts. Use the exact conclusion '{EVIDENCE_ONLY_CONCLUSION}', "
        "exactly one Evidence/Source Excerpt/Quote/证据/原文片段 section, "
        "suggested_reading=[] and unsupported_parts=[], and no synthesis."
    ),
}


def judgment_messages(question: str, hits: tuple[SearchHit, ...]) -> list[tuple[str, str]]:
    return [
        ("system", JUDGMENT_SYSTEM_PROMPT),
        ("human", f"Question:\n{question}\n\nRetrieved chunks:\n{_hit_context(hits)}"),
    ]


def answer_messages(
    question: str,
    mode: AnswerMode,
    evidence_level: EvidenceLevel,
    hits: tuple[SearchHit, ...],
) -> list[tuple[str, str]]:
    return [
        ("system", f"{ANSWER_SYSTEM_PROMPT}\n\nSelected answer-mode contract:\n{MODE_INSTRUCTIONS[mode]}"),
        (
            "human",
            "\n".join(
                [
                    f"Question: {question}",
                    f"Answer mode: {mode.value}",
                    f"Evidence level: {evidence_level.value}",
                    f"Retrieved chunks:\n{_hit_context(hits)}",
                ]
            ),
        ),
    ]


def _hit_context(hits: tuple[SearchHit, ...]) -> str:
    return "\n\n".join(
        f"chunk_id: {hit.chunk_id}\npaper_id: {hit.paper_id}\ntext: {hit.text}"
        for hit in hits
    )
