import json
from urllib import request

from app.parser.models import DocumentParseResult


class BackendCallbackClient:
    def __init__(self, backend_base_url: str) -> None:
        self._backend_base_url = backend_base_url.rstrip("/")

    def report_success(self, parse_task_id: int, result: DocumentParseResult) -> None:
        self._post(
            parse_task_id,
            {
                "status": "SUCCEEDED",
                "pageCount": result.page_count,
                "paragraphCount": result.paragraph_count,
                "paragraphs": [
                    {
                        "pageNo": paragraph.page_no,
                        "paragraphIndex": paragraph.paragraph_index,
                        "text": paragraph.text,
                    }
                    for paragraph in result.paragraphs
                ],
            },
        )

    def report_failure(self, parse_task_id: int, error_code: str, error_message: str) -> None:
        self._post(
            parse_task_id,
            {
                "status": "FAILED",
                "errorCode": error_code,
                "errorMessage": error_message,
            },
        )

    def _post(self, parse_task_id: int, payload: dict[str, object]) -> None:
        body = json.dumps(payload).encode("utf-8")
        http_request = request.Request(
            f"{self._backend_base_url}/api/v1/internal/paper-parse-tasks/{parse_task_id}/callback",
            data=body,
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        with request.urlopen(http_request, timeout=10):
            pass
