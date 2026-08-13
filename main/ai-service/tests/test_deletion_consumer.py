from types import SimpleNamespace

from app.deletion import consumer as consumer_module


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
