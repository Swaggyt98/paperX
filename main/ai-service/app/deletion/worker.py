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
        try:
            logger.info("paper delete task started paper_id=%s job_id=%s", message.paper_id, message.job_id)
            self._store.delete_paper(message.paper_id)
            try:
                self._backend_client.report_paper_milvus_deleted(message.paper_id, message.job_id)
            except Exception as callback_exc:
                logger.warning(
                    "milvus deletion callback failed for paper %s: %s", message.paper_id, callback_exc
                )
            logger.info("paper delete task succeeded paper_id=%s job_id=%s", message.paper_id, message.job_id)
        except Exception as exc:
            logger.exception("paper delete task failed paper_id=%s: %s", message.paper_id, exc)
