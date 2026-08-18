from unittest.mock import MagicMock
import pytest

from app.parser.models import (
    DocumentParseResult,
    ParsedPage,
)
from app.parser.worker import ParseWorker, PaperParseMessage


def _empty_result(parser_used: str):
    return DocumentParseResult(
        page_count=0, paragraph_count=0, pages=[], paragraphs=[],
        parse_quality="OK", parser_used=parser_used,
    )


# NOTE: brief used ``MagicMock(side_effect=RuntimeError(...))`` as the parser
# directly, but MagicMock child attrs (``mock.parse``) do NOT inherit the
# parent side_effect, so primary.parse(content) would silently return a
# MagicMock instead of raising. We use small stub classes to make the intent
# explicit and consistent with how the worker actually invokes parsers
# (``parser.parse(content)``).
class _RaisingParser:
    def __init__(self, error: BaseException) -> None:
        self._error = error

    def parse(self, content: bytes) -> DocumentParseResult:
        raise self._error


class _ReturningParser:
    def __init__(self, result: DocumentParseResult) -> None:
        self._result = result

    def parse(self, content: bytes) -> DocumentParseResult:
        return self._result


def _no_scanned_gate():
    return MagicMock(return_value=MagicMock(is_scanned=False, reason=None))


def test_scanned_gate_skips_primary_and_reports_scanned():
    callback = MagicMock()
    worker = ParseWorker(
        storage=MagicMock(read_bytes=MagicMock(return_value=b"%PDF-1.4")),
        primary=_ReturningParser(_empty_result("DOCLING")),
        pymupdf=_ReturningParser(_empty_result("PYMUPDF")),
        pdfplumber=_ReturningParser(_empty_result("PDFPLUMBER")),
        scanned_gate=MagicMock(return_value=MagicMock(is_scanned=True, reason="low_text_density")),
        callback_client=callback,
    )
    worker.handle(PaperParseMessage(paper_id=1, parse_task_id=42, knowledge_base_id=1, object_key="x"))
    callback.report_failure.assert_called_once()
    err = callback.report_failure.call_args.args
    assert err[1] == "PARSER_SCANNED"
    callback.report_success.assert_not_called()


def test_fallback_chain_docling_then_pymupdf_then_pdfplumber():
    callback = MagicMock()
    worker = ParseWorker(
        storage=MagicMock(read_bytes=MagicMock(return_value=b"%PDF-1.4")),
        primary=_RaisingParser(RuntimeError("docling unavailable")),
        pymupdf=_ReturningParser(_empty_result("PYMUPDF")),
        pdfplumber=_ReturningParser(_empty_result("PDFPLUMBER")),
        scanned_gate=_no_scanned_gate(),
        callback_client=callback,
    )
    worker.handle(PaperParseMessage(paper_id=1, parse_task_id=7, knowledge_base_id=1, object_key="k"))
    callback.report_success.assert_called_once()
    # NOTE: worker passes ``result`` as a positional arg, so the value lives
    # in ``call_args.args[1]`` rather than ``call_args.kwargs["result"]``.
    result = callback.report_success.call_args.args[1]
    assert result.parser_used == "PYMUPDF"


def test_all_providers_failed_reports_parser_failed():
    callback = MagicMock()
    worker = ParseWorker(
        storage=MagicMock(read_bytes=MagicMock(return_value=b"%PDF-1.4")),
        primary=_RaisingParser(RuntimeError("a")),
        pymupdf=_RaisingParser(RuntimeError("b")),
        pdfplumber=_RaisingParser(RuntimeError("c")),
        scanned_gate=_no_scanned_gate(),
        callback_client=callback,
    )
    worker.handle(PaperParseMessage(paper_id=1, parse_task_id=1, knowledge_base_id=1, object_key="k"))
    callback.report_failure.assert_called_once()
    err = callback.report_failure.call_args.args
    assert err[1] == "PARSER_FAILED"
    callback.report_success.assert_not_called()


def test_etag_idempotency_passes_through_to_callback():
    callback = MagicMock()
    worker = ParseWorker(
        storage=MagicMock(read_bytes=MagicMock(return_value=b"%PDF-1.4")),
        primary=_ReturningParser(_empty_result("DOCLING")),
        pymupdf=_ReturningParser(_empty_result("PYMUPDF")),
        pdfplumber=_ReturningParser(_empty_result("PDFPLUMBER")),
        scanned_gate=_no_scanned_gate(),
        callback_client=callback,
    )
    worker.handle(PaperParseMessage(
        paper_id=1, parse_task_id=99, knowledge_base_id=1, object_key="z", file_etag="abc123"
    ))
    assert callback.report_success.call_args.kwargs.get("file_etag") == "abc123"
