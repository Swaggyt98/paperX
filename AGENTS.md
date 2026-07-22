# 项目资料使用规则

处理任何任务前，阅读 `docs/` 中的文档，尤其是：

- `docs/PRD/科研助手 AI Agent 产品需求文档 PRD v0.1.pdf`
- `docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md`
- `docs/superpowers/specs/` 中与当前功能相关的设计文档
- `docs/superpowers/plans/` 中与当前功能相关的实施计划

开发实现必须以 TDD 文档中的技术栈、模块职责、数据模型、API 契约和测试用例编号为准。

开始新功能前，先阅读 `docs/superpowers/` 中已有的相关设计和计划，确认历史决策、当前完成范围和遗留事项，避免重复设计或误判进度。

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

# 环境与依赖文档规则

- 根目录 `SETUP.md` 是环境安装、依赖同步、服务启动和本地验收步骤的唯一操作文档；不要在各模块 README 中重复维护同一套操作步骤。
- 新增、删除或升级依赖，以及修改本地部署、启动或环境配置步骤时，必须在同一次变更中更新根目录 `SETUP.md`。
- `SETUP.md` 必须清楚写明环境创建与激活、依赖安装与同步、服务启动和验证步骤，确保新开发者可以从干净环境运行项目。
- AI 服务依赖统一维护在 `main/ai-service/requirements.txt`，`pyproject.toml` 只引用该文件，禁止在两处重复维护依赖列表。
- 需要专用软件源的依赖（例如 GPU 版 PyTorch）必须在 `SETUP.md` 中单独注明安装命令及原因。

# 开发进度维护规则

每完成一个功能，都在该文件中“开发进度”一栏（没有则新建）标明当前开发进度。

- 只有经过对应测试或验收的功能才能标记为“已完成”。
- 仅完成设计或实施计划时，必须明确标记为“设计完成”或“计划完成”，不能标记为功能已完成。
- 更新进度时写明日期、功能范围、当前状态，以及相关设计文档或关键 commit。
- 开始开发前先核对本栏，完成开发后在提交代码前更新本栏。

# 开发进度

更新时间：2026-07-22

| 状态 | 功能 | 当前进度 | 相关记录 |
|---|---|---|---|
| 已完成 | 前端 MVP 研究工作台 | 已实现登录、知识库列表与创建、知识库详情、PDF 上传、论文状态展示和论文详情段落查看。 | `docs/superpowers/specs/2026-07-18-frontend-mvp-workbench-design.md`，commit `4956e87` |
| 已完成 | PDF 解析 MVP 链路 | 已实现 RabbitMQ 消费、MinIO 读取、PDF fallback 文本解析、Backend 回调、任务日志和解析状态更新。 | commit `59f5557` |
| 已完成 | 解析结果入库 | 已实现 `paper_paragraphs` 入库、解析结果查询和前端论文详情展示；Backend、AI 服务和前端相关测试已通过。 | commit `efdae76` |
| 已完成 | RAG 数据层 | 已实现解析提交后 Embedding 消息、单活 RabbitMQ worker、页内混合切块、512 维校验、Milvus 幂等替换、知识库内检索及解析/Embedding 重投幂等保护；本地显式启用 `local` 后无需手工配置内部令牌。已完成人工 PDF 上传、解析、向量化与中英文检索验收；Backend 30 项、AI 42 项、Frontend 15 项及真实 Milvus `EMB-INT-001/002` 均通过。 | `docs/superpowers/specs/2026-07-20-rag-data-layer-design.md`，`docs/superpowers/plans/2026-07-20-rag-data-layer.md`，commit `14e87bd` |
| 实现完成，真实兼容验收待完成 | OpenAI-compatible 模型能力协商 | 2026-07-21 自动化回归 `253 passed, 1 skipped`；Provider 专项 `38 passed`，API 错误映射专项 `15 passed`。Provider 已显式关闭 LangChain/OpenAI 根客户端重试，并以单飞锁保护冷协商和缓存失效后的重新协商；普通缓存命中不经过全局锁。Prompt JSON fenced 解析只接受末行完整闭合的代码围栏。已使用 `https://api.deepseek.com` / `deepseek-v4-flash` 完成脱敏的真实 Provider 冒烟：合成 `SearchHit` 的 `judge` 与 `answer` 分别返回 `EvidenceJudgment`、`AnswerDraft`，协商方式为 `json_mode`。未运行个人知识库端到端验收：Milvus 和基础设施端口在监听，但 Backend `8080`、AI HTTP `8000`、Frontend `3000` 未启动，且未选择已有索引知识库；不启动服务、不虚构知识库 ID。无效密钥检查未改写 Git 忽略的 `main/.env`，改由专项单测证明 `401/403/429/5xx` 与超时不触发四种模式重试，并由 Agent API 专项测试证明映射为 `QA_MODEL_FAILED`。 | `docs/superpowers/specs/2026-07-21-openai-compatible-model-negotiation-design.md`，`docs/superpowers/plans/2026-07-21-openai-compatible-model-negotiation.md`，commits `93adb31`、`0e077fb`、`fae6173`、`b7cd0dd`、`b17513c`，`.superpowers/sdd/model-negotiation-final-fixes-report.md` |
| 实现完成，自动化回归通过，真实链路验收未通过 | QA/Agent 问答 MVP | 已实现个人知识库同步问答的显式 LangGraph、Agent 内部 API、Backend 会话/持久化/引用校验、七种回答模式、前端 QA 工作区、确定性 Eval smoke runner 与 50 问人工复核质量门禁入口。OpenAI-compatible 能力协商与 `main/.env` 本地配置已实现，真实 DeepSeek 调用可生成带引用回答。2026-07-22 在知识库 `3019` 的真实验收中确认三类阻塞缺陷：首次或偶发请求返回 `QA_MODEL_FAILED`；完全相同的问题和完全相同的 8 条检索命中在消息 `14` 回答成功、消息 `16` 却误判为 `QA_EVIDENCE_NOT_FOUND`；消息 `18`（“MoCo v1用的什么数据集”）返回 `QA_RESPONSE_INVALID`，而现有失败记录和 AI 日志未保留足够的安全诊断信息，暂时无法区分模型 Schema 失败与 Backend 引用契约失败。故真实 8 步验收未通过，50 问专家质量门禁仍未执行，不得标记为“已完成”。最近完整自动化回归为 AI `253 passed, 1 skipped`、Backend `84/84`、Frontend Vitest `34/34`、生产构建通过；Playwright 17 个用例显示 `ok`，但 Windows teardown `kill EPERM` 仍没有干净 exit 0。下一阶段先按 TDD 修复错误可观测性、瞬时模型失败恢复、证据判断稳定性和结构化响应恢复，再重新执行真实验收。 | `docs/superpowers/specs/2026-07-20-qa-agent-mvp-design.md`，`docs/superpowers/plans/2026-07-20-qa-agent-mvp.md`，`docs/superpowers/specs/2026-07-21-openai-compatible-model-negotiation-design.md`，`docs/superpowers/plans/2026-07-21-openai-compatible-model-negotiation.md`，commits `de2569d`、`0e6df96`、`8a164a4..1d300e0`、`e35b6d1`、`ea4c15e`、`109eec4`、`c2b9ccd`、`fd59203`、`7439e00`、`6d31dbb`、`49d53a3`、`93adb31`、`d6079c3`、`0e077fb`、`fae6173`、`b7cd0dd`、`b17513c`、`1e5699f` |
<<<<<<< HEAD
=======

2026-07-22 后续验证：单独重启 Backend 后旧对话第一个问题必报 QA_RESPONSE_INVALID，相同问题再问一次即正常。现象与回答模式无关，仅与重启后首次请求有关。Root cause 推测为 DeepSeek API 瞬态抖动导致 _negotiate() 四种结构化输出方法在第一轮全部失败。已在 _structured_output() 中添加协商失败后 1.5s 延迟单次重试。三类阻塞缺陷（错误可观测性、瞬时模型失败恢复、证据判断稳定性、结构化响应恢复）尚未修复。
>>>>>>> 69339b6 (docs: record openai-compatible design)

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
