import logging

from app.parser.models import DocumentParseResult, ParsedPage, ParsedParagraph, PdfLocation
from app.parser.scanned_gate import DetectionResult
from app.parser.worker import PaperParseMessage, ParseWorker


class FakeStorage:
    def read_bytes(self, object_key: str) -> bytes:
        assert object_key == "knowledge-bases/3001/papers/test/sample.pdf"
        return b"%PDF-1.7\nsample"


class FakeParser:
    def parse(self, content: bytes) -> DocumentParseResult:
        assert content.startswith(b"%PDF")
        return DocumentParseResult(
            page_count=1,
            paragraph_count=1,
            pages=[ParsedPage(page_no=1, text="sample paragraph")],
            paragraphs=[
                ParsedParagraph(
                    page_no=1,
                    paragraph_index=0,
                    text="sample paragraph",
                    location=PdfLocation(1, (0.0, 0.0, 612.0, 792.0), 612.0, 792.0, 0, ((72.0, 700.0, 240.0, 714.0),)),
                ),
            ],
            parse_quality="OK",
        )


class FailingParser:
    def parse(self, content: bytes) -> DocumentParseResult:
        raise RuntimeError("parser failed")


class RecordingCallbackClient:
    def __init__(self) -> None:
        self.calls: list[tuple[int, dict[str, object]]] = []

    def report_success(
        self,
        parse_task_id: int,
        result: DocumentParseResult,
        file_etag: str | None = None,
    ) -> None:
        self.calls.append(
            (
                parse_task_id,
                {
                    "status": "SUCCEEDED",
                    "pageCount": result.page_count,
                    "paragraphCount": result.paragraph_count,
                },
            )
        )

    def report_failure(self, parse_task_id: int, error_code: str, error_message: str) -> None:
        self.calls.append(
            (
                parse_task_id,
                {
                    "status": "FAILED",
                    "errorCode": error_code,
                    "errorMessage": error_message,
                },
            )
        )


def _no_scanned_gate(content: bytes) -> DetectionResult:
    return DetectionResult(
        is_scanned=False,
        reason=None,
        pages_with_low_text=0,
        pages_with_high_image=0,
    )


def test_parse_worker_reports_success(caplog) -> None:
    caplog.set_level(logging.INFO)
    callback_client = RecordingCallbackClient()
    worker = ParseWorker(
        FakeStorage(),
        FakeParser(),
        # pymupdf + pdfplumber fallbacks must NOT be reached when primary succeeds;
        # use FailingParser() to assert the chain stops after the first success.
        FailingParser(),
        FailingParser(),
        _no_scanned_gate,
        callback_client,
    )

    worker.handle(
        PaperParseMessage(
            paper_id=4001,
            parse_task_id=5001,
            knowledge_base_id=3001,
            object_key="knowledge-bases/3001/papers/test/sample.pdf",
        )
    )

    assert callback_client.calls == [
        (
            5001,
            {
                "status": "SUCCEEDED",
                "pageCount": 1,
                "paragraphCount": 1,
            },
        )
    ]
    # New worker emits "parse success task=%s paper=%s parser=%s pages=%s" on
    # the first parser that yields a result.
    assert any(
        record.levelname == "INFO" and "parse success" in record.getMessage()
        for record in caplog.records
    )


def test_parse_worker_reports_failure_when_all_parsers_fail(caplog) -> None:
    caplog.set_level(logging.INFO)
    callback_client = RecordingCallbackClient()
    worker = ParseWorker(
        FakeStorage(),
        FailingParser(),
        FailingParser(),
        FailingParser(),
        _no_scanned_gate,
        callback_client,
    )

    worker.handle(
        PaperParseMessage(
            paper_id=4001,
            parse_task_id=5001,
            knowledge_base_id=3001,
            object_key="knowledge-bases/3001/papers/test/sample.pdf",
        )
    )

    assert callback_client.calls == [
        (
            5001,
            {
                "status": "FAILED",
                "errorCode": "PARSER_FAILED",
                "errorMessage": "all providers failed: Docling/PyMuPDF/pdfplumber",
            },
        )
    ]
    # Each failed provider emits a warning; the final aggregate does NOT need a
    # separate log line (report_failure carries the aggregated message).
    assert sum(
        1
        for record in caplog.records
        if record.levelname == "WARNING" and "falling back" in record.getMessage()
    ) == 3
