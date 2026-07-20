import logging

from app.core import rabbitmq_worker


class RecordingConsumer:
    started = False

    def __init__(self, settings):
        self.settings = settings

    def start(self) -> None:
        RecordingConsumer.started = True


def test_worker_entrypoint_starts_rabbitmq_consumer(monkeypatch, caplog) -> None:
    caplog.set_level(logging.INFO)
    RecordingConsumer.started = False
    monkeypatch.setenv("PAPERX_INTERNAL_TOKEN", "test-internal-token")
    monkeypatch.setattr(rabbitmq_worker, "RabbitMqParseConsumer", RecordingConsumer)

    rabbitmq_worker.main()

    assert RecordingConsumer.started is True
    assert "starting paperx parse worker" in caplog.text
