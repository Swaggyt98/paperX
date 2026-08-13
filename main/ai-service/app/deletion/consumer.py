import json
import logging

from app.core.settings import Settings
from app.deletion.worker import PaperDeleteTaskMessage, PaperDeleteWorker
from app.embedding.store import MilvusChunkStore
from app.core.backend_client import BackendCallbackClient

logger = logging.getLogger(__name__)
INT64_MAX = 2**63 - 1


def decode_delete_message(body):
    payload = json.loads(body.decode("utf-8"))
    for field in ("paperId", "jobId"):
        value = payload[field]
        if type(value) is not int or value <= 0 or value > INT64_MAX:
            raise ValueError(f"{field} must be a positive integer")
    return PaperDeleteTaskMessage(
        paper_id=payload["paperId"],
        job_id=payload["jobId"],
    )


def handle_delete_delivery(channel, delivery_tag, body, worker) -> None:
    try:
        message = decode_delete_message(body)
    except (UnicodeDecodeError, json.JSONDecodeError, KeyError, TypeError, ValueError) as exc:
        logger.error("paper delete message rejected delivery_tag=%s: %s", delivery_tag, exc)
        channel.basic_nack(delivery_tag=delivery_tag, requeue=False)
        return
    try:
        worker.handle(message)
    except Exception:
        logger.exception(
            "paper delete delivery failed paper_id=%s job_id=%s",
            message.paper_id,
            message.job_id,
        )
        channel.basic_nack(delivery_tag=delivery_tag, requeue=True)
        return
    channel.basic_ack(delivery_tag=delivery_tag)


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
            handle_delete_delivery(ch, method.delivery_tag, body, worker)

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
