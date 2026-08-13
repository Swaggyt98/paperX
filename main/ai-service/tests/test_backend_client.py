import json
from urllib.error import HTTPError

import pytest

from app.core import backend_client
from app.core.backend_client import BackendCallbackClient
from app.parser.models import DocumentParseResult, ParsedPage, ParsedParagraph, PdfLocation


class FakeResponse:
    def __init__(self, body: bytes = b"") -> None:
        self._body = body

    def __enter__(self):
        return self

    def __exit__(self, exc_type, exc, traceback) -> None:
        pass

    def read(self) -> bytes:
        return self._body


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
        paragraphs=[
            ParsedParagraph(
                page_no=1,
                paragraph_index=0,
                text="sample paragraph",
                location=PdfLocation(1, (10.0, 20.0, 622.0, 812.0), 612.0, 792.0, 0, ((72.0, 700.0, 240.0, 714.0),)),
            )
        ],
        parse_quality="OK",
    )

    BackendCallbackClient("http://localhost:8080", "test-internal-token").report_success(5001, result)

    body = json.loads(requests[0][0].data.decode("utf-8"))
    assert requests[0][0].headers["X-paperx-internal-token"] == "test-internal-token"
    assert body["paragraphs"][0]["pageNo"] == 1
    assert body["paragraphs"][0]["paragraphIndex"] == 0
    assert body["paragraphs"][0]["text"] == "sample paragraph"
    assert body["paragraphs"][0]["location"] == {
        "pageNo": 1,
        "pageBox": [10.0, 20.0, 622.0, 812.0],
        "pageWidth": 612.0,
        "pageHeight": 792.0,
        "sourceRotation": 0,
        "lineRects": [[72.0, 700.0, 240.0, 714.0]],
    }
    assert "bbox" not in body["paragraphs"][0]
    assert len(body["paragraphs"]) == 1


def test_embedding_source_and_status_contract(monkeypatch) -> None:
    requests = []

    def fake_urlopen(http_request, timeout):
        requests.append((http_request, timeout))
        if http_request.method == "GET":
            return FakeResponse(
                b'{"paperId":4001,"knowledgeBaseId":3001,'
                b'"embeddingStatus":"SUCCEEDED","embeddingVersion":"bge-small-zh-v1.5-v1","paragraphs":['
                b'{"id":7001,"pageNo":1,"paragraphIndex":0,"text":"traceable"}]}'
            )
        return FakeResponse()

    monkeypatch.setattr(backend_client.request, "urlopen", fake_urlopen)
    client = BackendCallbackClient("http://localhost:8080", "test-internal-token")

    source = client.get_embedding_source(4001)
    client.report_embedding_status(
        4001,
        "FAILED",
        "EMB_MODEL_FAILED",
        "model unavailable",
        embedding_version="bge-small-zh-v1.5-v1",
    )

    assert source is not None
    assert source.paper_id == 4001
    assert source.knowledge_base_id == 3001
    assert source.embedding_status == "SUCCEEDED"
    assert source.embedding_version == "bge-small-zh-v1.5-v1"
    assert source.paragraphs[0].id == 7001
    assert requests[0][0].full_url.endswith("/api/v1/internal/papers/4001/paragraphs")
    assert requests[0][0].headers["X-paperx-internal-token"] == "test-internal-token"
    assert json.loads(requests[1][0].data.decode("utf-8")) == {
        "status": "FAILED",
        "embeddingVersion": "bge-small-zh-v1.5-v1",
        "errorCode": "EMB_MODEL_FAILED",
        "errorMessage": "model unavailable",
    }


def test_embedding_source_maps_only_http_404_to_missing(monkeypatch) -> None:
    def missing(*args, **kwargs):
        raise HTTPError("http://backend", 404, "not found", None, None)

    monkeypatch.setattr(backend_client.request, "urlopen", missing)

    assert BackendCallbackClient("http://localhost:8080", "token").get_embedding_source(4001) is None


def test_embedding_source_propagates_backend_failures(monkeypatch) -> None:
    def unavailable(*args, **kwargs):
        raise HTTPError("http://backend", 503, "unavailable", None, None)

    monkeypatch.setattr(backend_client.request, "urlopen", unavailable)

    with pytest.raises(HTTPError) as error:
        BackendCallbackClient("http://localhost:8080", "token").get_embedding_source(4001)

    assert error.value.code == 503


def test_milvus_delete_callback_includes_job_id(monkeypatch) -> None:
    requests = []

    def fake_urlopen(http_request, timeout):
        requests.append(http_request)
        return FakeResponse()

    monkeypatch.setattr(backend_client.request, "urlopen", fake_urlopen)

    BackendCallbackClient("http://localhost:8080", "token").report_paper_milvus_deleted(4001, 77)

    assert requests[0].method == "DELETE"
    assert requests[0].full_url.endswith(
        "/api/v1/internal/papers/4001/milvus-delete?jobId=77"
    )
