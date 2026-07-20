import pytest
from pymilvus import DataType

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

    def describe_collection(self, collection_name: str):
        return {
            "fields": [
                {"name": "chunk_id", "type": DataType.VARCHAR, "is_primary": True, "params": {"max_length": 120}},
                {"name": "knowledge_base_id", "type": DataType.INT64, "params": {}},
                {"name": "paper_id", "type": DataType.INT64, "params": {}},
                {"name": "paragraph_id", "type": DataType.INT64, "params": {}},
                {"name": "paragraph_ids", "type": DataType.JSON, "params": {}},
                {"name": "page_no", "type": DataType.INT64, "params": {}},
                {"name": "chunk_index", "type": DataType.INT64, "params": {}},
                {"name": "text", "type": DataType.VARCHAR, "params": {"max_length": 65535}},
                {"name": "embedding_model", "type": DataType.VARCHAR, "params": {"max_length": 255}},
                {"name": "embedding", "type": DataType.FLOAT_VECTOR, "params": {"dim": 4}},
            ]
        }

    def describe_index(self, collection_name: str, index_name: str):
        return {"field_name": "embedding", "metric_type": "COSINE"}

    def load_collection(self, collection_name: str):
        self.loaded = collection_name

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
    assert not hasattr(client, "loaded")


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
    assert client.loaded == "paper_chunks"


def test_existing_collection_rejects_wrong_vector_dimension() -> None:
    client = FakeMilvusClient()
    original_describe = client.describe_collection

    def wrong_dimension(collection_name: str):
        description = original_describe(collection_name)
        description["fields"][-1]["params"]["dim"] = 3
        return description

    client.describe_collection = wrong_dimension
    store = MilvusChunkStore("localhost", 19530, "paper_chunks", 4, client=client)

    with pytest.raises(RuntimeError, match="dimension"):
        store.search(3001, [1.0, 0.0, 0.0, 0.0], 5)


def test_existing_collection_rejects_wrong_primary_key() -> None:
    client = FakeMilvusClient()
    original_describe = client.describe_collection

    def wrong_primary_key(collection_name: str):
        description = original_describe(collection_name)
        description["fields"][0]["is_primary"] = False
        return description

    client.describe_collection = wrong_primary_key
    store = MilvusChunkStore("localhost", 19530, "paper_chunks", 4, client=client)

    with pytest.raises(RuntimeError, match="schema"):
        store.search(3001, [1.0, 0.0, 0.0, 0.0], 5)


class ConcurrentCreateClient(FakeMilvusClient):
    def __init__(self) -> None:
        super().__init__()
        self.exists = False
        self.create_calls = 0

    def has_collection(self, collection_name: str) -> bool:
        self.has_collection_calls += 1
        return self.exists

    def prepare_index_params(self):
        class IndexParams:
            def add_index(self, **kwargs):
                pass

        return IndexParams()

    def create_collection(self, **kwargs):
        self.create_calls += 1
        self.exists = True
        raise RuntimeError("collection already exists")


def test_collection_creation_recovers_when_another_process_wins_race() -> None:
    client = ConcurrentCreateClient()
    store = MilvusChunkStore("localhost", 19530, "paper_chunks", 4, client=client)

    hits = store.search(3001, [1.0, 0.0, 0.0, 0.0], 5)

    assert client.create_calls == 1
    assert client.has_collection_calls == 2
    assert hits[0].paper_id == 4001
