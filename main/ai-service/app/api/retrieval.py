from functools import lru_cache
import hmac
from typing import Annotated

from fastapi import APIRouter, Depends, Header, HTTPException
from pydantic import BaseModel, Field

from app.core.settings import Settings
from app.embedding.provider import SentenceTransformerEmbeddingProvider
from app.embedding.store import MilvusChunkStore
from app.retrieval.service import RetrievalService


class SearchRequest(BaseModel):
    knowledgeBaseId: int = Field(gt=0)
    query: str = Field(min_length=1)
    topK: int = Field(default=5, ge=1, le=20)


class SearchResult(BaseModel):
    chunkId: str
    text: str
    score: float
    paperId: int
    paragraphId: int
    paragraphIds: list[int]
    pageNo: int


class SearchResponse(BaseModel):
    results: list[SearchResult]


@lru_cache
def get_retrieval_service() -> RetrievalService:
    settings = Settings()
    provider = SentenceTransformerEmbeddingProvider(
        settings.embedding_model,
        settings.embedding_dimension,
    )
    store = MilvusChunkStore(
        settings.milvus_host,
        settings.milvus_port,
        settings.milvus_collection,
        settings.embedding_dimension,
    )
    return RetrievalService(provider, store, settings.embedding_dimension)


def require_internal_token(
    supplied: Annotated[str | None, Header(alias="X-PaperX-Internal-Token")] = None,
) -> None:
    if supplied is None or not hmac.compare_digest(supplied, Settings().internal_token):
        raise HTTPException(status_code=401, detail="Invalid internal service token.")


router = APIRouter(
    prefix="/api/v1/retrieval",
    tags=["retrieval"],
    dependencies=[Depends(require_internal_token)],
)


@router.post("/search", response_model=SearchResponse)
def search(
    request: SearchRequest,
    service: Annotated[RetrievalService, Depends(get_retrieval_service)],
) -> SearchResponse:
    query = request.query.strip()
    if not query:
        raise HTTPException(status_code=422, detail="Query must not be blank.")
    return SearchResponse(
        results=[
            SearchResult(
                chunkId=hit.chunk_id,
                text=hit.text,
                score=hit.score,
                paperId=hit.paper_id,
                paragraphId=hit.paragraph_id,
                paragraphIds=list(hit.paragraph_ids),
                pageNo=hit.page_no,
            )
            for hit in service.search(request.knowledgeBaseId, query, request.topK)
        ]
    )
