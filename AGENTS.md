# 项目资料使用规则

处理任何任务前，阅读 `docs/` 中的文档，尤其是：

- `docs/PRD/科研助手 AI Agent 产品需求文档 PRD v0.1.pdf`
- `docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md`

开发实现必须以 TDD 文档中的技术栈、模块职责、数据模型、API 契约和测试用例编号为准。

每次回复任务都要喊我一句“讨哥”。

# 项目文件规范

- 网站和应用代码统一放置于 `main/` 目录中。
- 相关文档统一放置于 `docs/` 目录中。
- 不要在项目根目录新增业务代码目录。
- 不要把前端、后端、AI 服务代码直接放到 `docs/` 或项目根目录。

# 固定项目骨架

项目必须严格按照以下结构开发：

```text
main/
├── README.md
├── docker-compose.yml
├── .env.example
├── frontend/
├── backend/
├── ai-service/
├── infra/
└── scripts/
```

## frontend

`main/frontend` 是前端应用目录，技术栈固定为：

- Next.js
- React
- TypeScript

前端代码必须按以下约定放置：

```text
main/frontend/src/
├── app/              # Next.js App Router 页面
├── components/       # UI 与业务组件
├── lib/              # API client、auth、utils
├── types/            # 前端共享类型
└── tests/            # unit/e2e 测试
```

页面和功能模块必须优先复用以下目录：

- `src/app/login`
- `src/app/dashboard`
- `src/app/knowledge-bases`
- `src/app/papers`
- `src/app/admin`
- `src/components/auth`
- `src/components/knowledge-base`
- `src/components/paper`
- `src/components/qa`
- `src/components/citation`
- `src/components/graph`
- `src/components/admin`

## backend

`main/backend` 是 Java 后端目录，技术栈固定为：

- Java 21
- Spring Boot
- Spring Security
- MySQL
- RabbitMQ
- Flyway

后端采用模块化单体，不要提前拆成多个 Java 微服务。

Java 包路径必须放在：

```text
main/backend/src/main/java/com/paperx/
```

业务模块必须优先放入以下包：

- `common`
- `config`
- `auth`
- `user`
- `knowledgebase`
- `paper`
- `qa`
- `citation`
- `graph`
- `admin`
- `deletion`

数据库迁移文件放在：

```text
main/backend/src/main/resources/db/migration/
```

后端测试放在：

```text
main/backend/src/test/java/com/paperx/
```

## ai-service

`main/ai-service` 是 Python AI 服务目录，技术栈固定为：

- Python
- FastAPI
- LangChain
- LangGraph
- MinerU 优先的 PDF 解析方案
- Milvus 向量检索

AI 服务代码必须按以下模块放置：

```text
main/ai-service/app/
├── main.py
├── core/
├── api/
├── parser/
├── embedding/
├── retrieval/
├── agent/
├── graph_builder/
├── eval/
└── schemas/
```

AI 服务测试和测试数据放在：

```text
main/ai-service/tests/
main/ai-service/fixtures/
```

## infra

`main/infra` 只放本地开发基础设施说明或配置，不放业务代码。

当前基础设施固定为：

- MySQL
- RabbitMQ
- MinIO
- Milvus

本地编排入口是：

```text
main/docker-compose.yml
```

## scripts

`main/scripts` 只放本地开发辅助脚本，例如启动、停止、清理本地环境。

不要把业务逻辑写进 `scripts/`。

# 开发约束

1. 新功能必须先对照 `docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md` 找到对应模块、API 契约和测试编号。
2. 如果 TDD 文档中已有模块边界，不要另起新目录或新服务。
3. 如果确实需要新增顶层目录、模块或服务，必须先说明原因并等待确认。
4. 后端保持模块化单体；不要为 MVP 提前创建微服务网关、服务注册中心或多后端服务。
5. AI 相关逻辑放在 `ai-service`，Java 后端只负责业务编排、权限、任务状态和数据一致性。
6. PDF 原文件和解析产物通过 MinIO 管理，不要散落在代码目录。
7. 向量数据通过 Milvus 管理，不要写入 MySQL blob 字段。
8. 异步解析、向量入库、图谱构建通过 RabbitMQ 编排。
9. 删除论文或知识库时必须考虑 MySQL、MinIO、Milvus、图谱和问答关联数据的清理。

# 技能使用策略

skill 放置于 `.agents/skills` 目录中。

处理任务时优先考虑以下 skills：

1. `superpowers/brainstorming`
   - 用于需求分析
   - 用于系统设计讨论
   - 用于方案比较
2. `superpowers/using-superpowers`
   - 先用再想
3. `init`
   - 初始化项目
   - 更新项目结构约束
4. `frontend-design`
   - UI 设计
5. `review`
   - 审查代码
6. `simplify`
   - 简化代码
