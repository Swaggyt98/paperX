import pytest

from app.deletion.worker import PaperDeleteTaskMessage, PaperDeleteWorker


class Store:
    def __init__(self) -> None:
        self.deleted = []

    def delete_paper(self, paper_id: int) -> None:
        self.deleted.append(paper_id)


class Backend:
    def __init__(self) -> None:
        self.callbacks = []

    def report_paper_milvus_deleted(self, paper_id: int, job_id: int) -> None:
        self.callbacks.append((paper_id, job_id))


def test_worker_forwards_job_id_to_callback() -> None:
    store = Store()
    backend = Backend()

    PaperDeleteWorker(store, backend).handle(
        PaperDeleteTaskMessage(paper_id=4001, job_id=77)
    )

    assert store.deleted == [4001]
    assert backend.callbacks == [(4001, 77)]


def test_worker_propagates_milvus_failure() -> None:
    class FailingStore:
        def delete_paper(self, paper_id: int) -> None:
            raise RuntimeError("milvus unavailable")

    with pytest.raises(RuntimeError, match="milvus unavailable"):
        PaperDeleteWorker(FailingStore(), Backend()).handle(
            PaperDeleteTaskMessage(paper_id=4001, job_id=77)
        )


def test_worker_propagates_callback_failure() -> None:
    class FailingBackend:
        def report_paper_milvus_deleted(self, paper_id: int, job_id: int) -> None:
            raise RuntimeError("backend unavailable")

    with pytest.raises(RuntimeError, match="backend unavailable"):
        PaperDeleteWorker(Store(), FailingBackend()).handle(
            PaperDeleteTaskMessage(paper_id=4001, job_id=77)
        )
