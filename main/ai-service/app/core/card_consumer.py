"""RabbitMQ consumer wiring for the card generator.

Mirrors ``RabbitMqEmbeddingConsumer``: connect via pika, declare a
durable topic exchange + queue + binding, dispatch each message to a
fresh ``CardWorker``. Errors are logged and acknowledged so a single
broken message does not stall the queue.
"""

from __future__ import annotations

import json
import logging
from typing import Callable

from pydantic import ValidationError

from app.card_generator.models import CardGenerationMessage
from app.card_generator.worker import CardBackendClient, CardWorker
from app.core.backend_client import BackendCallbackClient
from app.core.settings import Settings
from app.card_generator.provider import build_default_llm_client


logger = logging.getLogger(__name__)


def decode_card_message(body: bytes) -> CardGenerationMessage:
    payload = json.loads(body.decode("utf-8"))
    return CardGenerationMessage(
        paper_id=payload["paperId"],
        knowledge_base_id=payload["knowledgeBaseId"],
    )


class RabbitMqCardConsumer:
    def __init__(
        self,
        settings: Settings,
        backend: CardBackendClient | None = None,
        worker_factory: Callable[[CardBackendClient], CardWorker] | None = None,
    ) -> None:
        import pika  # local import keeps optional dep clean

        self._settings = settings
        credentials = pika.PlainCredentials(
            settings.rabbitmq_user, settings.rabbitmq_password
        )
        self._parameters = pika.ConnectionParameters(
            host=settings.rabbitmq_host,
            port=settings.rabbitmq_port,
            credentials=credentials,
        )
        self._backend: CardBackendClient = backend or BackendCallbackClient(
            settings.backend_base_url, settings.internal_token
        )
        self._worker_factory = worker_factory or self._default_worker_factory

    def _default_worker_factory(self, backend: CardBackendClient) -> CardWorker:
        llm = build_default_llm_client(
            model=self._settings.llm_model,
            api_key=self._settings.llm_api_key,
            base_url=self._settings.llm_base_url,
            timeout=self._settings.llm_timeout_seconds,
        )
        return CardWorker(backend=backend, llm=llm)

    def start(self) -> None:
        import pika

        connection = pika.BlockingConnection(self._parameters)
        channel = connection.channel()
        channel.exchange_declare(
            exchange=self._settings.card_rabbitmq_exchange,
            exchange_type="topic",
            durable=True,
        )
        channel.queue_declare(
            queue=self._settings.card_rabbitmq_queue,
            durable=True,
            arguments={"x-single-active-consumer": True},
        )
        channel.queue_bind(
            queue=self._settings.card_rabbitmq_queue,
            exchange=self._settings.card_rabbitmq_exchange,
            routing_key=self._settings.card_rabbitmq_routing_key,
        )
        worker = self._worker_factory(self._backend)
        channel.basic_qos(prefetch_count=1)

        def on_message(ch, method, properties, body):  # noqa: ARG001
            try:
                message = decode_card_message(body)
            except (json.JSONDecodeError, ValidationError, KeyError) as exc:
                logger.error(
                    "card_decode_failed body_bytes=%s err=%s",
                    len(body),
                    exc,
                )
                ch.basic_ack(delivery_tag=method.delivery_tag)
                return
            try:
                worker.handle(message)
            except Exception:  # noqa: BLE001
                logger.exception(
                    "card_unhandled_exception paper_id=%s", message.paper_id
                )
            ch.basic_ack(delivery_tag=method.delivery_tag)

        channel.basic_consume(
            queue=self._settings.card_rabbitmq_queue,
            on_message_callback=on_message,
        )
        logger.info(
            "listening rabbitmq queue=%s", self._settings.card_rabbitmq_queue
        )
        channel.start_consuming()


__all__ = ["RabbitMqCardConsumer", "decode_card_message"]
