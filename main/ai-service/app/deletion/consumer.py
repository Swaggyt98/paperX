import json
import logging

from app.core.settings import Settings
from app.deletion.worker import PaperDeleteTaskMessage, PaperDeleteWorker
from app.embedding.store import MilvusChunkStore
from app.core.backend_client import BackendCallbackClient

logger = logging.getLogger(__name__)
INT64_MAX = 2**63 - 1
MAX_RETRIES = 3
RETRY_DELAY_MS = 5_000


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


def _retry_count(properties) -> int:
    value = (getattr(properties, "headers", None) or {}).get("x-paperx-delete-retry", 0)
    return value if type(value) is int and value >= 0 else 0


def _publish_persistent(channel, routing_key, body, headers) -> None:
    import pika

    confirmed = channel.basic_publish(
        exchange="",
        routing_key=routing_key,
        body=body,
        properties=pika.BasicProperties(headers=headers, delivery_mode=2),
        mandatory=True,
    )
    if confirmed is False:
        raise RuntimeError("RabbitMQ did not confirm paper delete republish")


def handle_delete_delivery(channel, delivery_tag, body, worker, properties=None) -> None:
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
        retries = _retry_count(properties)
        if retries >= MAX_RETRIES:
            routing_key = RabbitMqDeleteConsumer.DLQ
            headers = {
                "x-paperx-delete-retry": retries,
                "x-paperx-delete-terminal": "retries-exhausted",
            }
        else:
            routing_key = RabbitMqDeleteConsumer.RETRY_QUEUE
            headers = {"x-paperx-delete-retry": retries + 1}
        try:
            _publish_persistent(channel, routing_key, body, headers)
        except Exception:
            logger.exception(
                "paper delete republish failed delivery_tag=%s routing_key=%s",
                delivery_tag,
                routing_key,
            )
            channel.basic_nack(delivery_tag=delivery_tag, requeue=True)
            return
        channel.basic_ack(delivery_tag=delivery_tag)
        return
    channel.basic_ack(delivery_tag=delivery_tag)


def configure_delete_channel(channel) -> None:
    channel.exchange_declare(
        exchange=RabbitMqDeleteConsumer.EXCHANGE,
        exchange_type="topic",
        durable=True,
    )
    channel.queue_declare(queue=RabbitMqDeleteConsumer.QUEUE, durable=True)
    channel.queue_bind(
        queue=RabbitMqDeleteConsumer.QUEUE,
        exchange=RabbitMqDeleteConsumer.EXCHANGE,
        routing_key=RabbitMqDeleteConsumer.ROUTING_KEY,
    )
    channel.queue_declare(
        queue=RabbitMqDeleteConsumer.RETRY_QUEUE,
        durable=True,
        arguments={
            "x-message-ttl": RETRY_DELAY_MS,
            "x-dead-letter-exchange": RabbitMqDeleteConsumer.EXCHANGE,
            "x-dead-letter-routing-key": RabbitMqDeleteConsumer.ROUTING_KEY,
        },
    )
    channel.queue_declare(queue=RabbitMqDeleteConsumer.DLQ, durable=True)
    channel.basic_qos(prefetch_count=1)
    channel.confirm_delivery()


class RabbitMqDeleteConsumer:
    EXCHANGE = "paperx.paper.delete"
    QUEUE = "paperx.ai.delete"
    ROUTING_KEY = "paper.delete.requested"
    RETRY_QUEUE = "paperx.ai.delete.retry"
    DLQ = "paperx.ai.delete.dlq"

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
        configure_delete_channel(channel)
        worker = self._build_worker()

        def on_message(ch, method, properties, body):
            handle_delete_delivery(ch, method.delivery_tag, body, worker, properties)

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
