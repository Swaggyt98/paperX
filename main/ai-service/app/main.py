from fastapi import FastAPI

from app.api.agent import router as agent_router
from app.api.retrieval import router as retrieval_router

app = FastAPI(title="PaperX AI Service")
app.include_router(retrieval_router)
app.include_router(agent_router)


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok"}
