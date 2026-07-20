from app.core.embedding_consumer import EMBEDDING_QUEUE_ARGUMENTS, decode_embedding_message


def test_decode_embedding_message_from_java_rabbit_payload() -> None:
    message = decode_embedding_message(
        b'{"paperId":4001,"knowledgeBaseId":3001,'
        b'"embeddingVersion":"bge-small-zh-v1.5-v1"}'
    )

    assert message.paper_id == 4001
    assert message.knowledge_base_id == 3001
    assert message.embedding_version == "bge-small-zh-v1.5-v1"


def test_embedding_queue_serializes_workers() -> None:
    assert EMBEDDING_QUEUE_ARGUMENTS == {"x-single-active-consumer": True}
