import json
import logging

from app.core.backend_client import BackendCallbackClient
from app.core.settings import Settings
from app.embedding.models import EmbeddingTaskMessage
from app.embedding.provider import SentenceTransformerEmbeddingProvider
from app.embedding.store import MilvusChunkStore
from app.embedding.worker import EmbeddingWorker

logger = logging.getLogger(__name__)
EMBEDDING_QUEUE_ARGUMENTS = {"x-single-active-consumer": True}


def decode_embedding_message(body: bytes) -> EmbeddingTaskMessage:
    payload = json.loads(body.decode("utf-8"))
    return EmbeddingTaskMessage(
        paper_id=payload["paperId"],
        knowledge_base_id=payload["knowledgeBaseId"],
        embedding_version=payload["embeddingVersion"],
    )


class RabbitMqEmbeddingConsumer:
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

        connection = pika.BlockingConnection(self._parameters)
        channel = connection.channel()
        channel.exchange_declare(
            exchange=self._settings.embedding_rabbitmq_exchange,
            exchange_type="topic",
            durable=True,
        )
        channel.queue_declare(
            queue=self._settings.embedding_rabbitmq_queue,
            durable=True,
            arguments=EMBEDDING_QUEUE_ARGUMENTS,
        )
        channel.queue_bind(
            queue=self._settings.embedding_rabbitmq_queue,
            exchange=self._settings.embedding_rabbitmq_exchange,
            routing_key=self._settings.embedding_rabbitmq_routing_key,
        )
        worker = self._build_worker()
        channel.basic_qos(prefetch_count=1)

        def on_message(
            ch: pika.adapters.blocking_connection.BlockingChannel,
            method: pika.spec.Basic.Deliver,
            properties: pika.BasicProperties,
            body: bytes,
        ) -> None:
            del properties
            worker.handle(decode_embedding_message(body))
            ch.basic_ack(delivery_tag=method.delivery_tag)

        channel.basic_consume(
            queue=self._settings.embedding_rabbitmq_queue,
            on_message_callback=on_message,
        )
        logger.info("listening rabbitmq queue=%s", self._settings.embedding_rabbitmq_queue)
        channel.start_consuming()

    def _build_worker(self) -> EmbeddingWorker:
        provider = SentenceTransformerEmbeddingProvider(
            self._settings.embedding_model,
            self._settings.embedding_dimension,
        )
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
        return EmbeddingWorker(
            backend,
            provider,
            store,
            self._settings.embedding_dimension,
        )
