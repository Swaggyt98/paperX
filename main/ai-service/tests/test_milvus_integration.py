import os
import uuid

import pytest

if os.getenv("RUN_MILVUS_TESTS") != "1":
    pytest.skip("set RUN_MILVUS_TESTS=1 to run real Milvus tests", allow_module_level=True)

pytest.importorskip("pymilvus")

from app.embedding.models import PaperChunk
from app.embedding.store import MilvusChunkStore


def make_chunk(paper_id: int, knowledge_base_id: int, paragraph_id: int, text: str) -> PaperChunk:
    return PaperChunk(
        chunk_id=f"paper-{paper_id}-v1-chunk-0",
        knowledge_base_id=knowledge_base_id,
        paper_id=paper_id,
        paragraph_id=paragraph_id,
        paragraph_ids=(paragraph_id,),
        page_no=1,
        chunk_index=0,
        text=text,
    )


@pytest.fixture
def store():
    from pymilvus import MilvusClient

    collection = f"paperx_test_{uuid.uuid4().hex}"
    value = MilvusChunkStore("localhost", 19530, collection, 4)
    yield value
    MilvusClient(uri="http://localhost:19530").drop_collection(collection_name=collection)


def test_emb_int_001_002_writes_traceable_chunks_and_isolates_knowledge_bases(store) -> None:
    first = make_chunk(4001, 3001, 7001, "first knowledge base")
    second = make_chunk(4002, 3002, 8001, "second knowledge base")
    vector = [1.0, 0.0, 0.0, 0.0]

    store.replace_paper_chunks([first], [vector], "test-v1")
    store.replace_paper_chunks([second], [vector], "test-v1")

    hits = store.search(3001, vector, 10)

    assert len(hits) == 1
    assert hits[0].paper_id == 4001
    assert hits[0].paragraph_id == 7001
    assert hits[0].page_no == 1


def test_replacing_same_paper_is_idempotent(store) -> None:
    value = make_chunk(4001, 3001, 7001, "same paper")
    vector = [1.0, 0.0, 0.0, 0.0]

    store.replace_paper_chunks([value], [vector], "test-v1")
    store.replace_paper_chunks([value], [vector], "test-v1")

    assert len(store.search(3001, vector, 10)) == 1
