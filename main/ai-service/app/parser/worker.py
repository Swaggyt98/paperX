from dataclasses import dataclass
import hashlib
import logging
from typing import Protocol

from app.parser.models import DocumentParseResult
from app.parser.scanned_gate import detect as detect_scanned

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class PaperParseMessage:
    paper_id: int
    parse_task_id: int
    knowledge_base_id: int
    object_key: str
    file_etag: str | None = None


class PaperStorage(Protocol):
    def read_bytes(self, object_key: str) -> bytes: ...


class ParseCallbackClient(Protocol):
    def report_success(
        self,
        parse_task_id: int,
        result: DocumentParseResult,
        file_etag: str | None = None,
    ) -> None: ...

    def report_failure(
        self,
        parse_task_id: int,
        error_code: str,
        error_message: str,
    ) -> None: ...


class ParserProvider(Protocol):
    def parse(self, content: bytes) -> DocumentParseResult: ...


class ParseWorker:
    def __init__(
        self,
        storage: PaperStorage,
        primary: ParserProvider,
        pymupdf: ParserProvider,
        pdfplumber: ParserProvider,
        scanned_gate,
        callback_client: ParseCallbackClient,
    ) -> None:
        self._storage = storage
        self._primary = primary
        self._pymupdf = pymupdf
        self._pdfplumber = pdfplumber
        self._gate = scanned_gate
        self._cb = callback_client

    def _call(self, parser: ParserProvider, content: bytes) -> DocumentParseResult:
        try:
            return parser.parse(content)
        except Exception as e:
            raise RuntimeError(f"parser_failed: {e}") from e

    def handle(self, message: PaperParseMessage) -> None:
        content = self._storage.read_bytes(message.object_key)
        file_etag = message.file_etag or hashlib.md5(content).hexdigest()

        gate = self._gate(content)
        if gate.is_scanned:
            logger.warning(
                "parse task scanned paper_id=%s reason=%s",
                message.paper_id, gate.reason,
            )
            self._cb.report_failure(
                message.parse_task_id,
                "PARSER_SCANNED",
                gate.reason or "scanned",
            )
            return

        providers = [
            (self._primary, "DOCLING"),
            (self._pymupdf, "PYMUPDF"),
            (self._pdfplumber, "PDFPLUMBER"),
        ]
        for parser, name in providers:
            try:
                result = self._call(parser, content)
                if result.parser_used != name:
                    # Provider returned an artifact without overriding parser_used;
                    # backfill the actually-used parser's tag.
                    object.__setattr__(result, "parser_used", name)
                self._cb.report_success(
                    message.parse_task_id, result, file_etag=file_etag
                )
                logger.info(
                    "parse success task=%s paper=%s parser=%s pages=%s",
                    message.parse_task_id, message.paper_id,
                    name, result.page_count,
                )
                return
            except Exception as exc:
                logger.warning(
                    "parse failed task=%s paper=%s provider=%s err=%s; falling back",
                    message.parse_task_id, message.paper_id, name, exc,
                )

        self._cb.report_failure(
            message.parse_task_id, "PARSER_FAILED",
            "all providers failed: Docling/PyMuPDF/pdfplumber",
        )
