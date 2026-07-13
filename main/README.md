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

## Development rule

Follow `docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md`.

