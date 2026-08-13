import json
import logging

from app.core.settings import Settings
from app.deletion.worker import PaperDeleteTaskMessage, PaperDeleteWorker
from app.embedding.store import MilvusChunkStore
from app.core.backend_client import BackendCallbackClient

logger = logging.getLogger(__name__)


def decode_delete_message(body):
    payload = json.loads(body.decode("utf-8"))
    return PaperDeleteTaskMessage(
        paper_id=payload["paperId"],
        job_id=payload["jobId"],
    )


class RabbitMqDeleteConsumer:
    EXCHANGE = "paperx.paper.delete"
    QUEUE = "paperx.ai.delete"
    ROUTING_KEY = "paper.delete.requested"

    def __init__(self, settings):
        import pika
        credentials = pika.PlainCredentials(settings.rabbitmq_user, settings.rabbitmq_password)
        self._parameters = pika.ConnectionParameters(
            host=settings.rabbitmq_host,
            port=settings.rabbitmq_port,
            credentials=credentials,
        )
        self._settings = settings

    def start(self):
        import pika
        logger.info(
            "connecting rabbitmq host=%s port=%s queue=%s",
            self._settings.rabbitmq_host,
            self._settings.rabbitmq_port,
            self.QUEUE,
        )
        connection = pika.BlockingConnection(self._parameters)
        channel = connection.channel()
        channel.exchange_declare(exchange=self.EXCHANGE, exchange_type="topic", durable=True)
        channel.queue_declare(queue=self.QUEUE, durable=True)
        channel.queue_bind(queue=self.QUEUE, exchange=self.EXCHANGE, routing_key=self.ROUTING_KEY)
        worker = self._build_worker()

        def on_message(ch, method, properties, body):
            del properties
            worker.handle(decode_delete_message(body))
            ch.basic_ack(delivery_tag=method.delivery_tag)

        channel.basic_consume(queue=self.QUEUE, on_message_callback=on_message)
        logger.info("listening rabbitmq queue=%s", self.QUEUE)
        channel.start_consuming()

    def _build_worker(self):
        store = MilvusChunkStore(
            self._settings.milvus_host,
            self._settings.milvus_port,
            self._settings.milvus_collection,
            self._settings.embedding_dimension,
        )
        backend = BackendCallbackClient(
            self._settings.backend_base_url,
            self._settings.internal_token,
        )
        return PaperDeleteWorker(store, backend)


def main() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")
    logger.info("starting paperx deletion worker")
    RabbitMqDeleteConsumer(Settings()).start()


if __name__ == "__main__":
    main()
