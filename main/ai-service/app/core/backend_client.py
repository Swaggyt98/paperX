import json
from urllib.error import HTTPError
from urllib import request

from app.embedding.models import EmbeddingSource, SourceParagraph
from app.parser.models import DocumentParseResult, PdfLocation


def _location_payload(location: PdfLocation | None) -> dict[str, object] | None:
    if location is None:
        return None
    return {
        "pageNo": location.page_no,
        "pageBox": list(location.page_box),
        "pageWidth": location.page_width,
        "pageHeight": location.page_height,
        "sourceRotation": location.source_rotation,
        "lineRects": [list(rect) for rect in location.line_rects],
    }


class BackendCallbackClient:
    def __init__(self, backend_base_url: str, internal_token: str) -> None:
        self._backend_base_url = backend_base_url.rstrip("/")
        self._internal_token = internal_token

    def report_success(
        self,
        parse_task_id: int,
        result: DocumentParseResult,
        file_etag: str | None = None,
    ) -> None:
        payload: dict[str, object] = {
            "status": "SUCCEEDED",
            "pageCount": result.page_count,
            "paragraphCount": result.paragraph_count,
            "paragraphs": [
                {
                    "pageNo": paragraph.page_no,
                    "paragraphIndex": paragraph.paragraph_index,
                    "text": paragraph.text,
                    "location": _location_payload(paragraph.location),
                }
                for paragraph in result.paragraphs
            ],
        }
        if file_etag is not None:
            payload["fileEtag"] = file_etag
        self._post(parse_task_id, payload)

    def report_failure(self, parse_task_id: int, error_code: str, error_message: str) -> None:
        self._post(
            parse_task_id,
            {
                "status": "FAILED",
                "errorCode": error_code,
                "errorMessage": error_message,
            },
        )

    def get_embedding_source(self, paper_id: int) -> EmbeddingSource | None:
        http_request = request.Request(
            f"{self._backend_base_url}/api/v1/internal/papers/{paper_id}/paragraphs",
            headers={"X-PaperX-Internal-Token": self._internal_token},
            method="GET",
        )
        try:
            with request.urlopen(http_request, timeout=10) as response:
                payload = json.loads(response.read().decode("utf-8"))
        except HTTPError as error:
            if error.code == 404:
                return None
            raise
        return EmbeddingSource(
            paper_id=payload["paperId"],
            knowledge_base_id=payload["knowledgeBaseId"],
            paragraphs=tuple(
                SourceParagraph(
                    id=paragraph["id"],
                    page_no=paragraph["pageNo"],
                    paragraph_index=paragraph["paragraphIndex"],
                    text=paragraph["text"],
                )
                for paragraph in payload["paragraphs"]
            ),
            embedding_status=payload["embeddingStatus"],
            embedding_version=payload.get("embeddingVersion"),
        )

    def report_embedding_status(
        self,
        paper_id: int,
        status: str,
        error_code: str | None = None,
        error_message: str | None = None,
        *,
        embedding_version: str,
    ) -> None:
        payload: dict[str, object] = {
            "status": status,
            "embeddingVersion": embedding_version,
        }
        if error_code is not None:
            payload["errorCode"] = error_code
            payload["errorMessage"] = error_message
        body = json.dumps(payload).encode("utf-8")
        http_request = request.Request(
            f"{self._backend_base_url}/api/v1/internal/papers/{paper_id}/embedding-status",
            data=body,
            headers={
                "Content-Type": "application/json",
                "X-PaperX-Internal-Token": self._internal_token,
            },
            method="POST",
        )
        with request.urlopen(http_request, timeout=10):
            pass



    def report_paper_milvus_deleted(self, paper_id: int, job_id: int) -> None:
        request_obj = request.Request(
            f"{self._backend_base_url}/api/v1/internal/papers/{paper_id}/milvus-delete?jobId={job_id}",
            headers={"X-PaperX-Internal-Token": self._internal_token},
            method="DELETE",
        )
        with request.urlopen(request_obj, timeout=10):
            pass

    def fetch_card_source(
        self, paper_id: int
    ) -> tuple[int, list[tuple[int, int, str]]] | None:
        http_request = request.Request(
            f"{self._backend_base_url}/api/v1/internal/papers/{paper_id}/paragraphs",
            headers={"X-PaperX-Internal-Token": self._internal_token},
            method="GET",
        )
        try:
            with request.urlopen(http_request, timeout=10) as response:
                payload = json.loads(response.read().decode("utf-8"))
        except HTTPError as error:
            if error.code == 404:
                return None
            raise
        paragraphs = [
            (paragraph["pageNo"], paragraph["paragraphIndex"], paragraph["text"])
            for paragraph in payload.get("paragraphs", [])
        ]
        return payload["knowledgeBaseId"], paragraphs

    def report_card(
        self,
        paper_id: int,
        status: str,
        fields=None,
        error_code: str | None = None,
        error_message: str | None = None,
    ) -> None:
        body_payload: dict[str, object] = {"status": status}
        if fields is not None:
            body_payload["fields"] = {
                "researchProblem": fields.research_problem,
                "method": fields.method,
                "experimentSetup": fields.experiment_setup,
                "datasets": fields.datasets,
                "baselines": fields.baselines,
                "results": fields.results,
                "conclusions": fields.conclusions,
                "limitations": fields.limitations,
                "recommendedQuestions": list(fields.recommended_questions),
            }
        if error_code is not None:
            body_payload["errorCode"] = error_code
            body_payload["errorMessage"] = error_message
        body = json.dumps(body_payload).encode("utf-8")
        http_request = request.Request(
            f"{self._backend_base_url}/api/v1/internal/papers/{paper_id}/structured-card",
            data=body,
            headers={
                "Content-Type": "application/json",
                "X-PaperX-Internal-Token": self._internal_token,
            },
            method="POST",
        )
        with request.urlopen(http_request, timeout=10):
            pass

    def _post(self, parse_task_id: int, payload: dict[str, object]) -> None:
        body = json.dumps(payload).encode("utf-8")
        http_request = request.Request(
            f"{self._backend_base_url}/api/v1/internal/paper-parse-tasks/{parse_task_id}/callback",
            data=body,
            headers={
                "Content-Type": "application/json",
                "X-PaperX-Internal-Token": self._internal_token,
            },
            method="POST",
        )
        with request.urlopen(http_request, timeout=10):
            pass
