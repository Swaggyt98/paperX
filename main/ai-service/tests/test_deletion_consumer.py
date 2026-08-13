import json
from types import SimpleNamespace

import pytest

from app.deletion import consumer as consumer_module


class Channel:
    def __init__(self, publish_result=True, publish_error: Exception | None = None) -> None:
        self.acks = []
        self.nacks = []
        self.publishes = []
        self.publish_result = publish_result
        self.publish_error = publish_error

    def basic_ack(self, delivery_tag) -> None:
        self.acks.append(delivery_tag)

    def basic_nack(self, delivery_tag, requeue) -> None:
        self.nacks.append((delivery_tag, requeue))

    def basic_publish(self, **kwargs):
        self.publishes.append(kwargs)
        if self.publish_error is not None:
            raise self.publish_error
        return self.publish_result


class Worker:
    def __init__(self, error: Exception | None = None) -> None:
        self.messages = []
        self.error = error

    def handle(self, message) -> None:
        self.messages.append(message)
        if self.error is not None:
            raise self.error


def test_handle_message_acks_only_after_success() -> None:
    channel = Channel()
    worker = Worker()

    consumer_module.handle_delete_delivery(
        channel, 12, b'{"paperId":4001,"jobId":77}', worker
    )

    assert worker.messages == [
        consumer_module.PaperDeleteTaskMessage(paper_id=4001, job_id=77)
    ]
    assert channel.acks == [12]
    assert channel.nacks == []


def test_handle_message_republishes_transient_failure_with_bounded_retry_metadata() -> None:
    channel = Channel()
    properties = SimpleNamespace(headers={"x-paperx-delete-retry": 1})

    consumer_module.handle_delete_delivery(
        channel,
        13,
        b'{"paperId":4001,"jobId":77}',
        Worker(RuntimeError("milvus unavailable")),
        properties,
    )

    assert channel.acks == [13]
    assert channel.nacks == []
    assert len(channel.publishes) == 1
    publish = channel.publishes[0]
    assert publish["exchange"] == ""
    assert publish["routing_key"] == consumer_module.RabbitMqDeleteConsumer.RETRY_QUEUE
    assert publish["body"] == b'{"paperId":4001,"jobId":77}'
    assert publish["mandatory"] is True
    assert publish["properties"].delivery_mode == 2
    assert publish["properties"].headers == {"x-paperx-delete-retry": 2}


def test_handle_message_routes_exhausted_failure_to_dlq_without_hot_requeue() -> None:
    channel = Channel()
    properties = SimpleNamespace(
        headers={"x-paperx-delete-retry": consumer_module.MAX_RETRIES}
    )

    consumer_module.handle_delete_delivery(
        channel,
        16,
        b'{"paperId":4001,"jobId":77}',
        Worker(RuntimeError("milvus unavailable")),
        properties,
    )

    assert channel.acks == [16]
    assert channel.nacks == []
    assert channel.publishes[0]["routing_key"] == consumer_module.RabbitMqDeleteConsumer.DLQ
    assert channel.publishes[0]["properties"].headers == {
        "x-paperx-delete-retry": consumer_module.MAX_RETRIES,
        "x-paperx-delete-terminal": "retries-exhausted",
    }


@pytest.mark.parametrize("publish_result,publish_error", [(False, None), (True, RuntimeError("broker down"))])
def test_handle_message_keeps_original_when_retry_publish_is_not_confirmed(
    publish_result, publish_error
) -> None:
    channel = Channel(publish_result=publish_result, publish_error=publish_error)

    consumer_module.handle_delete_delivery(
        channel,
        17,
        b'{"paperId":4001,"jobId":77}',
        Worker(RuntimeError("milvus unavailable")),
        SimpleNamespace(headers={}),
    )

    assert channel.acks == []
    assert channel.nacks == [(17, True)]


def test_handle_message_rejects_invalid_payload_without_requeue() -> None:
    channel = Channel()

    consumer_module.handle_delete_delivery(channel, 14, b'{"paperId":4001}', Worker())

    assert channel.acks == []
    assert channel.nacks == [(14, False)]


@pytest.mark.parametrize("field", ["paperId", "jobId"])
@pytest.mark.parametrize("invalid_value", [None, "1", [], True, False, 0, -1, 2**63])
def test_decode_delete_message_rejects_invalid_ids(field, invalid_value) -> None:
    payload = {"paperId": 4001, "jobId": 77, field: invalid_value}

    with pytest.raises(ValueError, match=f"{field} must be a positive integer"):
        consumer_module.decode_delete_message(json.dumps(payload).encode("utf-8"))


@pytest.mark.parametrize("field", ["paperId", "jobId"])
@pytest.mark.parametrize("invalid_value", [None, "1", [], True, False, 0, -1, 2**63])
def test_handle_message_rejects_invalid_ids_without_requeue(field, invalid_value) -> None:
    channel = Channel()
    payload = {"paperId": 4001, "jobId": 77, field: invalid_value}

    consumer_module.handle_delete_delivery(
        channel, 15, json.dumps(payload).encode("utf-8"), Worker()
    )

    assert channel.acks == []
    assert channel.nacks == [(15, False)]


def test_decode_delete_message_accepts_int64_max_ids() -> None:
    maximum = 2**63 - 1

    assert consumer_module.decode_delete_message(
        json.dumps({"paperId": maximum, "jobId": maximum}).encode("utf-8")
    ) == consumer_module.PaperDeleteTaskMessage(paper_id=maximum, job_id=maximum)


def test_configure_channel_declares_durable_retry_and_dlq_with_prefetch_and_confirms() -> None:
    calls = []

    class TopologyChannel:
        def __getattr__(self, name):
            return lambda **kwargs: calls.append((name, kwargs))

    consumer_module.configure_delete_channel(TopologyChannel())

    assert ("basic_qos", {"prefetch_count": 1}) in calls
    assert ("confirm_delivery", {}) in calls
    assert (
        "queue_declare",
        {
            "queue": consumer_module.RabbitMqDeleteConsumer.RETRY_QUEUE,
            "durable": True,
            "arguments": {
                "x-message-ttl": consumer_module.RETRY_DELAY_MS,
                "x-dead-letter-exchange": consumer_module.RabbitMqDeleteConsumer.EXCHANGE,
                "x-dead-letter-routing-key": consumer_module.RabbitMqDeleteConsumer.ROUTING_KEY,
            },
        },
    ) in calls
    assert (
        "queue_declare",
        {"queue": consumer_module.RabbitMqDeleteConsumer.DLQ, "durable": True},
    ) in calls


def test_build_worker_uses_configured_milvus_store_and_backend(monkeypatch) -> None:
    settings = SimpleNamespace(
        milvus_host="milvus.test",
        milvus_port=19531,
        milvus_collection="paper_chunks_test",
        embedding_dimension=384,
        backend_base_url="http://backend.test",
        internal_token="test-token",
    )
    created = {}
    store = object()
    backend = object()
    worker = object()

    def build_store(*args):
        created["store_args"] = args
        return store

    def build_backend(*args):
        created["backend_args"] = args
        return backend

    def build_worker(*args):
        created["worker_args"] = args
        return worker

    monkeypatch.setattr(consumer_module, "MilvusChunkStore", build_store)
    monkeypatch.setattr(consumer_module, "BackendCallbackClient", build_backend)
    monkeypatch.setattr(consumer_module, "PaperDeleteWorker", build_worker)
    consumer = object.__new__(consumer_module.RabbitMqDeleteConsumer)
    consumer._settings = settings

    assert consumer._build_worker() is worker
    assert created == {
        "store_args": ("milvus.test", 19531, "paper_chunks_test", 384),
        "backend_args": ("http://backend.test", "test-token"),
        "worker_args": (store, backend),
    }


def test_main_starts_delete_consumer(monkeypatch) -> None:
    settings = object()
    started = []

    class Consumer:
        def __init__(self, actual_settings) -> None:
            assert actual_settings is settings

        def start(self) -> None:
            started.append(True)

    monkeypatch.setattr(consumer_module, "Settings", lambda: settings)
    monkeypatch.setattr(consumer_module, "RabbitMqDeleteConsumer", Consumer)

    consumer_module.main()

    assert started == [True]
