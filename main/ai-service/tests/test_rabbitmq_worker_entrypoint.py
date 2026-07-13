from app.core import rabbitmq_worker


class RecordingConsumer:
    started = False

    def __init__(self, settings):
        self.settings = settings

    def start(self) -> None:
        RecordingConsumer.started = True


def test_worker_entrypoint_starts_rabbitmq_consumer(monkeypatch) -> None:
    RecordingConsumer.started = False
    monkeypatch.setattr(rabbitmq_worker, "RabbitMqParseConsumer", RecordingConsumer)

    rabbitmq_worker.main()

    assert RecordingConsumer.started is True
