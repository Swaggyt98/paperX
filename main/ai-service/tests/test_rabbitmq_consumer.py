from app.core.rabbitmq_consumer import decode_parse_message


def test_decode_parse_message_from_java_rabbit_payload() -> None:
    message = decode_parse_message(
        b'{"paperId":4001,"parseTaskId":5001,"knowledgeBaseId":3001,'
        b'"objectKey":"knowledge-bases/3001/papers/test/sample.pdf"}'
    )

    assert message.paper_id == 4001
    assert message.parse_task_id == 5001
    assert message.knowledge_base_id == 3001
    assert message.object_key == "knowledge-bases/3001/papers/test/sample.pdf"
