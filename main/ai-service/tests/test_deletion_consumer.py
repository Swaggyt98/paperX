import json
from types import SimpleNamespace

import pytest

from app.deletion import consumer as consumer_module


class Channel:
    def __init__(self) -> None:
        self.acks = []
        self.nacks = []

    def basic_ack(self, delivery_tag) -> None:
        self.acks.append(delivery_tag)

    def basic_nack(self, delivery_tag, requeue) -> None:
        self.nacks.append((delivery_tag, requeue))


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


def test_handle_message_requeues_worker_failure() -> None:
    channel = Channel()

    consumer_module.handle_delete_delivery(
        channel,
        13,
        b'{"paperId":4001,"jobId":77}',
        Worker(RuntimeError("milvus unavailable")),
    )

    assert channel.acks == []
    assert channel.nacks == [(13, True)]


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
