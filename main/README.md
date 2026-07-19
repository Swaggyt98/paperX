# PaperX Research Assistant

Monorepo for the PaperX research assistant MVP.

## Applications

- `frontend`: Next.js + React + TypeScript user and admin UI.
- `backend`: Java Spring Boot modular monolith for business APIs.
- `ai-service`: Python FastAPI service for parsing, embedding, RAG, agents, graphs, and evals.
- `infra`: local development infrastructure notes/config.
- `scripts`: local helper scripts.

## Local services

The intended local dependencies are:

- MySQL
- RabbitMQ
- MinIO
- Milvus

Use `.env.example` as the starting point for local configuration.

## Local parsing loop

Start the infrastructure first:

```powershell
docker compose up -d
```

Run the backend:

```powershell
cd main/backend
mvn spring-boot:run
```

Run the AI HTTP service when you need `/health` or later AI APIs:

```powershell
cd main/ai-service
uvicorn app.main:app --host 127.0.0.1 --port 8000
```

Run the PDF parse worker before uploading papers:

```powershell
cd main/ai-service
python -m app.core.rabbitmq_worker
```

The backend declares the durable `paperx.ai.parse` queue and publishes upload parse messages.
The worker consumes those messages, reads the PDF from MinIO, extracts fallback text, and calls the backend parse callback.

## Development rule

Follow `docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md`.
