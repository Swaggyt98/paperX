from enum import Enum
from typing import Annotated, Literal

from pydantic import BaseModel, Field, StringConstraints, model_validator


NonBlankUncertainty = Annotated[
    str, StringConstraints(strip_whitespace=True, min_length=1, max_length=2000)
]


class AnswerMode(str, Enum):
    CONCISE = "concise"
    DETAILED = "detailed"
    ACADEMIC = "academic"
    TABLE_COMPARE = "table_compare"
    REVIEW = "review"
    EXPERIMENT_DESIGN = "experiment_design"
    EVIDENCE_ONLY = "evidence_only"


class SupportLabel(str, Enum):
    DIRECT = "DIRECT"
    INDIRECT = "INDIRECT"
    IRRELEVANT = "IRRELEVANT"


class EvidenceLevel(str, Enum):
    HIGH = "HIGH"
    MEDIUM = "MEDIUM"
    LOW = "LOW"


class EvidenceDecision(BaseModel):
    chunk_id: str
    support: SupportLabel


class ConflictView(BaseModel):
    chunk_ids: list[str] = Field(min_length=1)


class EvidenceJudgment(BaseModel):
    decisions: list[EvidenceDecision]
    conflict_views: list[ConflictView] = Field(default_factory=list)


class AnswerSection(BaseModel):
    heading: str
    content: str
    citation_chunk_ids: list[str]


class AnswerDraft(BaseModel):
    conclusion: str
    conclusion_citation_chunk_ids: list[str] = Field(min_length=1)
    sections: list[AnswerSection]
    suggested_reading: list[str]
    unsupported_parts: list[str]
    uncertainty: NonBlankUncertainty
    contains_inference: bool


class AgentCitation(BaseModel):
    label: str
    chunk_id: str
    paper_id: int
    paragraph_id: int
    page_no: int
    quote_text: str
    support_claim: str


class RetrievedPaper(BaseModel):
    paper_id: int
    score: float


class ReviewBucket(BaseModel):
    bucket_type: str = Field(min_length=1)
    label: str = Field(min_length=1)
    summary: str = Field(min_length=1)
    chunk_ids: list[str] = Field(min_length=1)
    paper_ids: list[int] = Field(min_length=1)


class RetrievalMapping(BaseModel):
    chunk_id: str = Field(min_length=1)
    paper_id: int = Field(gt=0)
    paragraph_ids: list[int] = Field(min_length=1)


class AgentResult(BaseModel):
    status: Literal["ANSWERED", "REFUSED"]
    answer: str
    citations: list[AgentCitation] = Field(default_factory=list)
    evidence_level: EvidenceLevel | None = None
    retrieved_papers: list[RetrievedPaper] = Field(default_factory=list)
    uncertainty: NonBlankUncertainty
    error_code: str | None = None
    missing_evidence: list[str] = Field(default_factory=list)
    suggested_paper_directions: list[str] = Field(default_factory=list)
    retrieval_chunk_ids: list[str] = Field(default_factory=list)
    retrieval_mappings: list[RetrievalMapping] = Field(default_factory=list)
    review_buckets: list[ReviewBucket] = Field(default_factory=list)

    @model_validator(mode="after")
    def validate_status_contract(self) -> "AgentResult":
        if self.status == "ANSWERED" and self.evidence_level is None:
            raise ValueError("answered results require evidence_level")
        if self.status == "REFUSED":
            if self.error_code != "QA_EVIDENCE_NOT_FOUND":
                raise ValueError("refused results require QA_EVIDENCE_NOT_FOUND")
            if self.citations:
                raise ValueError("refused results cannot contain citations")
        return self


class InvalidAgentOutput(ValueError):
    pass
