from dataclasses import dataclass
import os


@dataclass(frozen=True)
class Settings:
    backend_base_url: str = os.getenv("BACKEND_BASE_URL", "http://localhost:8080")
    minio_endpoint: str = os.getenv("MINIO_ENDPOINT", "localhost:9000")
    minio_access_key: str = os.getenv("MINIO_ACCESS_KEY", "paperx")
    minio_secret_key: str = os.getenv("MINIO_SECRET_KEY", "paperx123")
    minio_bucket: str = os.getenv("MINIO_BUCKET", "paperx-papers")
    rabbitmq_host: str = os.getenv("RABBITMQ_HOST", "localhost")
    rabbitmq_port: int = int(os.getenv("RABBITMQ_PORT", "5672"))
    rabbitmq_user: str = os.getenv("RABBITMQ_USER", "paperx")
    rabbitmq_password: str = os.getenv("RABBITMQ_PASSWORD", "paperx")
    rabbitmq_exchange: str = os.getenv("RABBITMQ_EXCHANGE", "paperx.paper.parse")
    rabbitmq_routing_key: str = os.getenv("RABBITMQ_ROUTING_KEY", "paper.parse.requested")
    rabbitmq_queue: str = os.getenv("RABBITMQ_QUEUE", "paperx.ai.parse")
