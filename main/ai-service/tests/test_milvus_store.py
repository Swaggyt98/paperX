from app.embedding.models import PaperChunk
from app.embedding.store import MilvusChunkStore


class FakeMilvusClient:
    def __init__(self) -> None:
        self.deleted = []
        self.inserted = []
        self.flushed = []
        self.searches = []
        self.has_collection_calls = 0

    def has_collection(self, collection_name: str) -> bool:
        self.has_collection_calls += 1
        return True

    def delete(self, **kwargs):
        self.deleted.append(kwargs)

    def insert(self, **kwargs):
        self.inserted.append(kwargs)

    def flush(self, **kwargs):
        self.flushed.append(kwargs)

    def search(self, **kwargs):
        self.searches.append(kwargs)
        return [[
            {
                "id": "paper-4001-v1-chunk-0",
                "distance": 0.91,
                "entity": {
                    "text": "traceable",
                    "paper_id": 4001,
                    "paragraph_id": 7001,
                    "paragraph_ids": [7001, 7002],
                    "page_no": 1,
                },
            }
        ]]


def chunk() -> PaperChunk:
    return PaperChunk(
        chunk_id="paper-4001-v1-chunk-0",
        knowledge_base_id=3001,
        paper_id=4001,
        paragraph_id=7001,
        paragraph_ids=(7001, 7002),
        page_no=1,
        chunk_index=0,
        text="traceable",
    )


def test_replace_paper_chunks_deletes_old_rows_and_inserts_traceable_metadata() -> None:
    client = FakeMilvusClient()
    store = MilvusChunkStore("localhost", 19530, "paper_chunks", 4, client=client)

    store.replace_paper_chunks([chunk()], [[1.0, 0.0, 0.0, 0.0]], "test-v1")

    assert client.deleted == [{
        "collection_name": "paper_chunks",
        "filter": "paper_id == 4001",
    }]
    assert client.inserted[0]["data"] == [{
        "chunk_id": "paper-4001-v1-chunk-0",
        "knowledge_base_id": 3001,
        "paper_id": 4001,
        "paragraph_id": 7001,
        "paragraph_ids": [7001, 7002],
        "page_no": 1,
        "chunk_index": 0,
        "text": "traceable",
        "embedding_model": "test-v1",
        "embedding": [1.0, 0.0, 0.0, 0.0],
    }]
    assert len(client.flushed) == 2
    assert client.has_collection_calls == 1


def test_search_always_filters_knowledge_base_and_maps_citation_metadata() -> None:
    client = FakeMilvusClient()
    store = MilvusChunkStore("localhost", 19530, "paper_chunks", 4, client=client)

    hits = store.search(3001, [1.0, 0.0, 0.0, 0.0], 5)

    assert client.searches[0]["filter"] == "knowledge_base_id == 3001"
    assert client.searches[0]["limit"] == 5
    assert hits[0].chunk_id == "paper-4001-v1-chunk-0"
    assert hits[0].score == 0.91
    assert hits[0].paper_id == 4001
    assert hits[0].paragraph_ids == (7001, 7002)
    assert hits[0].page_no == 1
