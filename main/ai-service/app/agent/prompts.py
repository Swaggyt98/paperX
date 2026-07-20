from app.agent.models import AnswerMode, EvidenceLevel
from app.embedding.models import SearchHit


INFERENCE_NOTICE = "以下为基于论文证据的推断，不是论文原文结论。"

JUDGMENT_SYSTEM_PROMPT = """You judge whether retrieved paper chunks support a question.
Return decisions only for the supplied chunk IDs. Unknown chunk IDs are forbidden.
Label each supplied chunk DIRECT, INDIRECT, or IRRELEVANT."""

ANSWER_SYSTEM_PROMPT = f"""Answer only from the supplied personal knowledge-base chunks.
unknown chunk IDs, library-external datasets, and unsupported claims are forbidden.
Every conclusion and experiment-design recommendation must cite supplied chunk IDs.
If the answer contains inference, include this sentence verbatim: {INFERENCE_NOTICE}"""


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
        ("system", ANSWER_SYSTEM_PROMPT),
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
