import json

from app.core import backend_client
from app.core.backend_client import BackendCallbackClient
from app.parser.models import DocumentParseResult, ParsedPage, ParsedParagraph


class FakeResponse:
    def __enter__(self):
        return self

    def __exit__(self, exc_type, exc, traceback) -> None:
        pass


def test_success_callback_payload_includes_paragraphs(monkeypatch) -> None:
    requests = []

    def fake_urlopen(http_request, timeout):
        requests.append((http_request, timeout))
        return FakeResponse()

    monkeypatch.setattr(backend_client.request, "urlopen", fake_urlopen)
    result = DocumentParseResult(
        page_count=1,
        paragraph_count=1,
        pages=[ParsedPage(page_no=1, text="sample paragraph")],
        paragraphs=[ParsedParagraph(page_no=1, paragraph_index=0, text="sample paragraph")],
        parse_quality="OK",
    )

    BackendCallbackClient("http://localhost:8080").report_success(5001, result)

    body = json.loads(requests[0][0].data.decode("utf-8"))
    assert body["paragraphs"] == [
        {
            "pageNo": 1,
            "paragraphIndex": 0,
            "text": "sample paragraph",
        }
    ]
