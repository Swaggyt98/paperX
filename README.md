# PaperX Research Assistant / 科研助手 AI Agent

## 中文

PaperX 是一个面向高校和科研人员的 AI 科研助手项目。项目目标是帮助用户创建个人论文知识库，并支持 PDF 论文上传、解析、结构化阅读、基于知识库问答、段落级引用、PDF 高亮溯源和知识图谱展示。

### 技术栈

- 前端：Next.js + React + TypeScript
- 后端：Java 21 + Spring Boot 模块化单体
- AI 服务：Python + FastAPI + LangChain + LangGraph
- PDF 解析：MinerU 优先，PyMuPDF / pdfplumber 补充
- 数据库：MySQL
- 向量库：Milvus
- 消息队列：RabbitMQ
- 对象存储：MinIO
- 测试：JUnit、pytest、Vitest、Playwright、AI Eval

### 项目结构

```text
paperX/
├── AGENTS.md          # 项目开发约束
├── docs/              # PRD、TDD 等项目文档
└── main/              # 应用代码
    ├── frontend/      # Next.js 前端
    ├── backend/       # Spring Boot 后端
    ├── ai-service/    # Python AI 服务
    ├── infra/         # 本地基础设施说明
    ├── scripts/       # 本地开发脚本
    └── docker-compose.yml
```


## English

PaperX is an AI research assistant for researchers and university users. It helps users build personal paper knowledge bases and supports PDF upload, parsing, structured reading, knowledge-base Q&A, paragraph-level citations, PDF highlight tracing, and knowledge graph views.

### Tech Stack

- Frontend: Next.js + React + TypeScript
- Backend: Java 21 + Spring Boot modular monolith
- AI service: Python + FastAPI + LangChain + LangGraph
- PDF parsing: MinerU first, with PyMuPDF / pdfplumber as supplements
- Database: MySQL
- Vector database: Milvus
- Message queue: RabbitMQ
- Object storage: MinIO
- Testing: JUnit, pytest, Vitest, Playwright, AI Eval

### Project Structure

```text
paperX/
├── AGENTS.md          # Development rules
├── docs/              # PRD, TDD, and project documents
└── main/              # Application code
    ├── frontend/      # Next.js frontend
    ├── backend/       # Spring Boot backend
    ├── ai-service/    # Python AI service
    ├── infra/         # Local infrastructure notes
    ├── scripts/       # Local development scripts
    └── docker-compose.yml
```


