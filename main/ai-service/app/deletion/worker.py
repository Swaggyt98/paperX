import logging
from dataclasses import dataclass

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class PaperDeleteTaskMessage:
    paper_id: int
    job_id: int


class PaperDeleteWorker:
    def __init__(self, store, backend_client) -> None:
        self._store = store
        self._backend_client = backend_client

    def handle(self, message: PaperDeleteTaskMessage) -> None:
        logger.info("paper delete task started paper_id=%s job_id=%s", message.paper_id, message.job_id)
        self._store.delete_paper(message.paper_id)
        self._backend_client.report_paper_milvus_deleted(message.paper_id, message.job_id)
        logger.info("paper delete task succeeded paper_id=%s job_id=%s", message.paper_id, message.job_id)
