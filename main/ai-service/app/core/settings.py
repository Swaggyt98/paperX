from dataclasses import dataclass, field
import os
from pathlib import Path

from dotenv import dotenv_values


LOCAL_INTERNAL_TOKEN = "paperx-local-development-token"
PROJECT_ENV_FILE = Path(__file__).resolve().parents[3] / ".env"


def load_project_env(path: Path = PROJECT_ENV_FILE) -> None:
    for name, value in dotenv_values(path).items():
        if name.startswith(("LLM_", "QA_")) and value is not None:
            os.environ.setdefault(name, value)


load_project_env()


def _internal_token() -> str:
    token = os.getenv("PAPERX_INTERNAL_TOKEN")
    if token is not None and token.strip():
        return token
    return LOCAL_INTERNAL_TOKEN


@dataclass(frozen=True)
class Settings:
    backend_base_url: str = os.getenv("BACKEND_BASE_URL", "http://localhost:8080")
    internal_token: str = field(default_factory=_internal_token)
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
    embedding_rabbitmq_exchange: str = os.getenv(
        "RABBITMQ_EMBEDDING_EXCHANGE", "paperx.paper.embedding"
    )
    embedding_rabbitmq_routing_key: str = os.getenv(
        "RABBITMQ_EMBEDDING_ROUTING_KEY", "paper.embedding.requested"
    )
    embedding_rabbitmq_queue: str = os.getenv(
        "RABBITMQ_EMBEDDING_QUEUE", "paperx.ai.embedding"
    )
    milvus_host: str = os.getenv("MILVUS_HOST", "localhost")
    milvus_port: int = int(os.getenv("MILVUS_PORT", "19530"))
    milvus_collection: str = os.getenv(
        "MILVUS_COLLECTION", "paper_chunks_bge_small_zh_v1_5_v1"
    )
    embedding_model: str = os.getenv("EMBEDDING_MODEL", "BAAI/bge-small-zh-v1.5")
    embedding_dimension: int = int(os.getenv("EMBEDDING_DIMENSION", "512"))
    llm_base_url: str = field(
        default_factory=lambda: os.getenv("LLM_BASE_URL", "https://api.openai.com/v1")
    )
    llm_api_key: str = field(default_factory=lambda: os.getenv("LLM_API_KEY", ""))
    llm_model: str = field(default_factory=lambda: os.getenv("LLM_MODEL", ""))
    llm_timeout_seconds: float = field(
        default_factory=lambda: float(os.getenv("LLM_TIMEOUT_SECONDS", "60"))
    )
    card_rabbitmq_exchange: str = os.getenv(
        "RABBITMQ_CARD_EXCHANGE", "paperx.paper.card"
    )
    card_rabbitmq_routing_key: str = os.getenv(
        "RABBITMQ_CARD_ROUTING_KEY", "card.generate.requested"
    )
    card_rabbitmq_queue: str = os.getenv(
        "RABBITMQ_CARD_QUEUE", "paperx.ai.card"
    )

    qa_retrieval_top_k: int = field(
        default_factory=lambda: int(os.getenv("QA_RETRIEVAL_TOP_K", "8"))
    )
