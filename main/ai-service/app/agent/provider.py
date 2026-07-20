from typing import Any, Protocol

from app.agent.models import AnswerDraft, AnswerMode, EvidenceJudgment, EvidenceLevel
from app.agent.prompts import answer_messages, judgment_messages
from app.embedding.models import SearchHit


class LLMProvider(Protocol):
    def judge(self, question: str, hits: tuple[SearchHit, ...]) -> EvidenceJudgment: ...

    def answer(
        self,
        question: str,
        mode: AnswerMode,
        evidence_level: EvidenceLevel,
        hits: tuple[SearchHit, ...],
    ) -> AnswerDraft: ...


class OpenAICompatibleLLMProvider:
    def __init__(
        self,
        model: str,
        api_key: str,
        base_url: str,
        timeout: float,
        chat_model: Any | None = None,
    ) -> None:
        if chat_model is None:
            from langchain_openai import ChatOpenAI

            chat_model = ChatOpenAI(
                model=model,
                api_key=api_key,
                base_url=base_url,
                timeout=timeout,
            )
        self._chat_model = chat_model

    def judge(self, question: str, hits: tuple[SearchHit, ...]) -> EvidenceJudgment:
        result = self._chat_model.with_structured_output(EvidenceJudgment).invoke(
            judgment_messages(question, hits)
        )
        return EvidenceJudgment.model_validate(result)

    def answer(
        self,
        question: str,
        mode: AnswerMode,
        evidence_level: EvidenceLevel,
        hits: tuple[SearchHit, ...],
    ) -> AnswerDraft:
        result = self._chat_model.with_structured_output(AnswerDraft).invoke(
            answer_messages(question, mode, evidence_level, hits)
        )
        return AnswerDraft.model_validate(result)
