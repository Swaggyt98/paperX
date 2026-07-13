from fastapi import FastAPI

app = FastAPI(title="PaperX AI Service")


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok"}

