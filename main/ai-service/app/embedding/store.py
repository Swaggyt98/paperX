from typing import Any

from app.embedding.models import PaperChunk, SearchHit


class MilvusChunkStore:
    def __init__(
        self,
        host: str,
        port: int,
        collection: str,
        dimension: int,
        client: Any | None = None,
    ) -> None:
        if client is None:
            from pymilvus import MilvusClient

            client = MilvusClient(uri=f"http://{host}:{port}")
        self._client = client
        self._collection = collection
        self._dimension = dimension
        self._collection_ready = False
        self._collection_loaded = False

    def replace_paper_chunks(
        self,
        chunks: list[PaperChunk],
        vectors: list[list[float]],
        model_id: str,
    ) -> None:
        if len(chunks) != len(vectors):
            raise ValueError("Chunk and vector counts must match.")
        self._ensure_collection()
        if not chunks:
            return
        self.delete_paper(chunks[0].paper_id)
        self._client.insert(
            collection_name=self._collection,
            data=[
                {
                    "chunk_id": chunk.chunk_id,
                    "knowledge_base_id": chunk.knowledge_base_id,
                    "paper_id": chunk.paper_id,
                    "paragraph_id": chunk.paragraph_id,
                    "paragraph_ids": list(chunk.paragraph_ids),
                    "page_no": chunk.page_no,
                    "chunk_index": chunk.chunk_index,
                    "text": chunk.text,
                    "embedding_model": model_id,
                    "embedding": vector,
                }
                for chunk, vector in zip(chunks, vectors, strict=True)
            ],
        )
        self._client.flush(collection_name=self._collection)

    def delete_paper(self, paper_id: int) -> None:
        self._ensure_collection()
        self._client.delete(
            collection_name=self._collection,
            filter=f"paper_id == {paper_id}",
        )
        self._client.flush(collection_name=self._collection)

    def search(
        self,
        knowledge_base_id: int,
        vector: list[float],
        top_k: int,
    ) -> list[SearchHit]:
        self._ensure_collection()
        if not self._collection_loaded:
            self._client.load_collection(collection_name=self._collection)
            self._collection_loaded = True
        results = self._client.search(
            collection_name=self._collection,
            data=[vector],
            anns_field="embedding",
            filter=f"knowledge_base_id == {knowledge_base_id}",
            limit=top_k,
            output_fields=[
                "text",
                "paper_id",
                "paragraph_id",
                "paragraph_ids",
                "page_no",
            ],
            search_params={"metric_type": "COSINE", "params": {}},
        )
        return [self._map_hit(hit) for hit in (results[0] if results else [])]

    def _ensure_collection(self) -> None:
        if self._collection_ready:
            return
        from pymilvus import DataType, MilvusClient

        if not self._client.has_collection(collection_name=self._collection):
            schema = MilvusClient.create_schema(auto_id=False, enable_dynamic_field=False)
            schema.add_field("chunk_id", DataType.VARCHAR, is_primary=True, max_length=120)
            schema.add_field("knowledge_base_id", DataType.INT64)
            schema.add_field("paper_id", DataType.INT64)
            schema.add_field("paragraph_id", DataType.INT64)
            schema.add_field("paragraph_ids", DataType.JSON)
            schema.add_field("page_no", DataType.INT64)
            schema.add_field("chunk_index", DataType.INT64)
            schema.add_field("text", DataType.VARCHAR, max_length=65535)
            schema.add_field("embedding_model", DataType.VARCHAR, max_length=255)
            schema.add_field("embedding", DataType.FLOAT_VECTOR, dim=self._dimension)

            index_params = self._client.prepare_index_params()
            index_params.add_index(
                field_name="embedding",
                index_type="AUTOINDEX",
                metric_type="COSINE",
            )
            try:
                self._client.create_collection(
                    collection_name=self._collection,
                    schema=schema,
                    index_params=index_params,
                    consistency_level="Strong",
                )
            except Exception:
                if not self._client.has_collection(collection_name=self._collection):
                    raise

        description = self._client.describe_collection(collection_name=self._collection)
        fields = {field["name"]: field for field in description["fields"]}
        expected_types = {
            "chunk_id": DataType.VARCHAR,
            "knowledge_base_id": DataType.INT64,
            "paper_id": DataType.INT64,
            "paragraph_id": DataType.INT64,
            "paragraph_ids": DataType.JSON,
            "page_no": DataType.INT64,
            "chunk_index": DataType.INT64,
            "text": DataType.VARCHAR,
            "embedding_model": DataType.VARCHAR,
            "embedding": DataType.FLOAT_VECTOR,
        }
        if (
            any(fields.get(name, {}).get("type") != data_type for name, data_type in expected_types.items())
            or not fields["chunk_id"].get("is_primary")
        ):
            raise RuntimeError(f"Milvus collection {self._collection} has an incompatible schema.")
        if fields["embedding"].get("params", {}).get("dim") != self._dimension:
            raise RuntimeError(
                f"Milvus collection {self._collection} has an incompatible vector dimension."
            )
        index = self._client.describe_index(
            collection_name=self._collection,
            index_name="embedding",
        )
        if index.get("field_name") != "embedding" or index.get("metric_type") != "COSINE":
            raise RuntimeError(f"Milvus collection {self._collection} requires a COSINE embedding index.")
        self._collection_ready = True

    @staticmethod
    def _map_hit(hit: dict[str, Any]) -> SearchHit:
        entity = hit["entity"]
        return SearchHit(
            chunk_id=str(hit["id"]),
            text=entity["text"],
            score=float(hit["distance"]),
            paper_id=int(entity["paper_id"]),
            paragraph_id=int(entity["paragraph_id"]),
            paragraph_ids=tuple(int(value) for value in entity["paragraph_ids"]),
            page_no=int(entity["page_no"]),
        )
