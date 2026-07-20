import json
import logging

from app.core.backend_client import BackendCallbackClient
from app.core.settings import Settings
from app.core.storage import MinioPaperStorage
from app.parser.provider import FallbackPdfParser
from app.parser.worker import PaperParseMessage, ParseWorker

logger = logging.getLogger(__name__)


def decode_parse_message(body: bytes) -> PaperParseMessage:
    payload = json.loads(body.decode("utf-8"))
    return PaperParseMessage(
        paper_id=payload["paperId"],
        parse_task_id=payload["parseTaskId"],
        knowledge_base_id=payload["knowledgeBaseId"],
        object_key=payload["objectKey"],
    )


class RabbitMqParseConsumer:
    def __init__(self, settings: Settings) -> None:
        import pika

        self._settings = settings
        credentials = pika.PlainCredentials(settings.rabbitmq_user, settings.rabbitmq_password)
        self._parameters = pika.ConnectionParameters(
            host=settings.rabbitmq_host,
            port=settings.rabbitmq_port,
            credentials=credentials,
        )

    def start(self) -> None:
        import pika

        logger.info(
            "connecting rabbitmq host=%s port=%s queue=%s",
            self._settings.rabbitmq_host,
            self._settings.rabbitmq_port,
            self._settings.rabbitmq_queue,
        )
        connection = pika.BlockingConnection(self._parameters)
        channel = connection.channel()
        channel.exchange_declare(
            exchange=self._settings.rabbitmq_exchange,
            exchange_type="topic",
            durable=True,
        )
        channel.queue_declare(queue=self._settings.rabbitmq_queue, durable=True)
        channel.queue_bind(
            queue=self._settings.rabbitmq_queue,
            exchange=self._settings.rabbitmq_exchange,
            routing_key=self._settings.rabbitmq_routing_key,
        )
        worker = ParseWorker(
            MinioPaperStorage(self._settings),
            FallbackPdfParser(),
            BackendCallbackClient(
                self._settings.backend_base_url,
                self._settings.internal_token,
            ),
        )

        def on_message(
            ch: pika.adapters.blocking_connection.BlockingChannel,
            method: pika.spec.Basic.Deliver,
            properties: pika.BasicProperties,
            body: bytes,
        ) -> None:
            del properties
            worker.handle(decode_parse_message(body))
            ch.basic_ack(delivery_tag=method.delivery_tag)

        channel.basic_consume(queue=self._settings.rabbitmq_queue, on_message_callback=on_message)
        logger.info("listening rabbitmq queue=%s", self._settings.rabbitmq_queue)
        channel.start_consuming()
