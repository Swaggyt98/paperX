from dataclasses import dataclass
import logging
from typing import Protocol

from app.parser.models import DocumentParseResult
from app.parser.provider import ParserProvider

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class PaperParseMessage:
    paper_id: int
    parse_task_id: int
    knowledge_base_id: int
    object_key: str


class PaperStorage(Protocol):
    def read_bytes(self, object_key: str) -> bytes:
        """Read PDF bytes by object key."""


class ParseCallbackClient(Protocol):
    def report_success(self, parse_task_id: int, result: DocumentParseResult) -> None:
        """Report successful parse result to Java backend."""

    def report_failure(self, parse_task_id: int, error_code: str, error_message: str) -> None:
        """Report failed parse result to Java backend."""


class ParseWorker:
    def __init__(
        self,
        storage: PaperStorage,
        parser: ParserProvider,
        callback_client: ParseCallbackClient,
    ) -> None:
        self._storage = storage
        self._parser = parser
        self._callback_client = callback_client

    def handle(self, message: PaperParseMessage) -> None:
        try:
            logger.info(
                "parse task started parse_task_id=%s paper_id=%s object_key=%s",
                message.parse_task_id,
                message.paper_id,
                message.object_key,
            )
            content = self._storage.read_bytes(message.object_key)
            result = self._parser.parse(content)
            self._callback_client.report_success(message.parse_task_id, result)
            logger.info(
                "parse task succeeded parse_task_id=%s paper_id=%s page_count=%s paragraph_count=%s",
                message.parse_task_id,
                message.paper_id,
                result.page_count,
                result.paragraph_count,
            )
        except Exception as exc:
            self._callback_client.report_failure(
                message.parse_task_id,
                "PARSER_FAILED",
                str(exc),
            )
            logger.exception(
                "parse task failed parse_task_id=%s paper_id=%s error=%s",
                message.parse_task_id,
                message.paper_id,
                exc,
            )
