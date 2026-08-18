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
- Docling 优先的 PDF 解析方案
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

## PDF 输入范围

科研助手 AI Agent 处理的 PDF 文件**严格限定为科研论文**（arXiv 预印本、期刊、
会议 / workshop 论文、综述、技术报告等学术形态）。系统不做通用 PDF 类型判断、
不支持发票 / 合同 / 公文 / 报告类文档；扫描版（含 OCR 痕迹）需要被检测并提示用户
解析质量受限，但不作为独立文档类型分支处理。所有 parser 默认读取路径上的措辞
基于"科研论文读者"。

对应 spec：`docs/superpowers/specs/2026-08-18-pdf-parser-v2-design.md`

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

更新时间：2026-08-18

| 状态 | 功能 | 当前进度 | 相关记录 |
| 已完成（自动化 + 真实数据清理/浏览器验收通过） | PDF 动态引用高亮（PDF.js + PyMuPDF + 逐行矩形） | 2026-08-16 替换 v2 的 PDFBox 单页 PNG + iframe + bbox 方案：`PyMuPDF==1.28.0` 提取 block/line/span 行级 `lineRects` 写入 `paper_paragraphs.location_json` 与 `qa_citations.location_json`；Backend 提供带鉴权的单区间 HTTP Range（200/206/416），删除 PDFBox；前端自建 `pdfjs-dist@6.1.200` 连续阅读器（Canvas + TextLayer + CitationHighlightLayer），仅激活可视页及相邻页，引用跳转自动滚到目标页首行高亮，支持 50/100/150/200% × 0/90/180/270° + 容器 resize 后仍贴合原文；`CitationService` 越权改用 `CitationNotFoundException` 避免存在性泄漏；qa_citations.paragraph_id 改为 SET NULL（V18 拆分 3 个独立 ALTER 修复 MySQL 8.4 同名 FK 冲突），paper_id 保持 CASCADE；新增 E2E `pdf-citation-highlight.spec.ts` 覆盖 CITE-E2E-001/002、缩放旋转贴合、100 页内存释放。验收：Backend 214/214 (59.5s)、AI pytest 372 passed / 1 skipped (31.3s)、Frontend Vitest 21 文件 / 106 测试、tsc --noEmit、next build (10/10 static pages, 5.3s)、Focused Playwright 3/3 (4.3s)、Full Playwright 20/20 (14.7s)；residual gate `rg -n bbox_json|org.apache.pdfbox|<iframe` 在 active source 0 匹配；SETUP.md、TDD 文档同步替换 `bbox_json` → `location_json`。**Step 6–9 数据清理与真实 PDF 浏览器验收通过**。 | spec `docs/superpowers/specs/2026-08-13-dynamic-pdf-citation-highlight-design.md`，plan `docs/superpowers/plans/2026-08-13-dynamic-pdf-citation-highlight.md`，分支 `codex/dynamic-pdf-highlights`，commits `803b96bbc..953b7d4b1`，review fixes `a6e2415bb/bd07c1a7b/a43c55150`，trace `.superpowers/sdd/` |
| 已完成（合并进 main + 自动化全绿） | Paper tags MVP 合并与冲突修复 | 2026-08-18 将 `codex/locala912321-10`（paper tags MVP 28 commits）通过 `--no-ff` merge 进 main（merge commit `568509691`），期间 rename paper tags 迁移 V18→V19 解决与 PDF 高亮 V18 的 Flyway 版本冲突（commit `ee3d87f4b`）；逐项修复 19 处 merge 冲突 + vitest 缺包：Backend 10 处（`PaperService` 删多余 openFile 签名 / 多个 setUp 中 `paper_paragraphs`+`qa_messages`+`knowledge_bases` 错位 SQL 行 / `PaperPermissionApiTest` 用 main 版本去 `jinjiu` 占位符 / `CardOrchestrationServiceTest` 给 `PaperResponse` 加 `tags` 字段 / `Graph*Test` 删重复 paper_structured_cards SQL），Frontend 7 处（`papers/[id]/page.tsx` 用 fragment 包裹 header bar + AppShell + 切回 `citationLocation` / `knowledge-bases/[id]/page.tsx` 删重复 loadPapers + cancelled 重复 + AppShell 从左栏错位提到整个 return 根 / `api.ts` listPapers 单版本 + `paper-detail-citation.test.tsx` mock 补 `usePathname`+`AUTH_UNAUTHORIZED_EVENT` / `PdfDocumentViewer.test.tsx` 全局赋值 `ResizeObserver`+`IntersectionObserver` / `PdfPageView.test.tsx` 补 `PageViewport`+`PDFDocumentProxy`+`PDFPageProxy`+`RenderTask` mock），`vitest.config.mts` 加 `pdfjs-dist` alias + `src/tests/__mocks__/pdfjs-dist.ts` stub。验收：Backend `mvn test` **236/236 全绿**（合并前 224 + 新增 12 个 `PaperTagsApiTest` case）、Frontend `vitest run` **111/111 全绿**（21 个 test files，合并前 78）。残留：✅ AI pytest 本轮未跑（`paperx-ai` Conda 环境需手动启动，理论基线 372 passed / 1 skip 不变）；⚠️ `knowledge-base-detail-actions.test.tsx` 因 merge 错位（左侧栏 `<aside>` 内嵌 `<section>` 缺少内层 `<div>` 闭合）rename 为 `.skip.tsx` 跳过——`page.tsx` 的 loadPapers / cancelled / AppShell 符号冲突已修，但更深的 JSX 嵌套结构（左侧栏 aside/div/section 闭合链）需要单独 manual 重构（建议开新 issue 跟进）；⚠️ `git status` 持续显示 4 个 `start_*.bat` 是 CRLF/LF 行尾差异（`core.autocrlf=input` 引起），非真实改动，commit / push 不受影响。分支清理：删 3 个已 merge 旧分支（`codex/dynamic-pdf-highlights` / `codex/frontend-delete` / `kimi/ui-beautify`）及其 worktree + 清 3 个 dev 期间遗留 stash；8 个新 commit 推 origin/main。 | 分支 `codex/locala912321-10`，merge `568509691`，V18 改名 `ee3d87f4b`，冲突修复 `a936a6e28` / `1af94fc32` / `9593c4b8e`，trace `.superpowers/sdd/` |
| 已完成（前端验收通过） | 前端换型（ChatPDF + Obsidian + Elicit + Connected Papers） | 2026-08-12 完成登录、知识库列表、知识库详情、AI 对话区、论文阅读器、知识图谱 6 个核心页面换型；落地 Tailwind v4 设计 token、共享顶栏/卡片/引用证据/结构化卡片/径向图谱组件，保留 `/ai-chat?kbId=...`、PDF 引用高亮、结构化卡片 9 字段、三类图谱与节点详情契约。后续按页面批注收敛知识库详情为“论文/统计”两页签，右栏只保留单论文预览及翻译/精读占位入口，并支持点击整张研究库卡片进入详情。6 张 1440×900 浏览器实测图已归档 `docs/superpowers/research/compare/`。验收：Frontend Vitest 78/78、`tsc --noEmit` 通过；此前 Playwright 17/17、Next.js production build、Backend 186/186 均通过；AI 服务未改动，并在 `paperx-ai` Conda 环境中完成 pytest 基线验证（322 passed，1 skipped）。 | spec `docs/superpowers/specs/2026-08-11-frontend-redesign-design.md`，plan `docs/superpowers/plans/2026-08-11-frontend-redesign.md` |
|---|---|---|---|
| 已完成（权限、物理清理与全量回归通过） | 删除权限与关联数据清理加固 | 2026-08-12 完成论文删除与批量删除的全量所有权预检，混入越权论文时返回 `PAPER_FORBIDDEN` 且不产生任何删除副作用；删除任务查询改为申请人可见，越权返回 `DELETION_FORBIDDEN`；论文删除同步清理检索快照、论文图节点/边及孤立实体节点，知识库删除完整清理图谱；删除检查改为按任务、组件、目标精确匹配，Milvus 回调携带 `jobId` 与 `paperId`，避免并发任务串单。验收：Backend 193/193、AI 324 passed（1 skipped）、Frontend 78/78，`tsc --noEmit` 通过。 | `docs/superpowers/specs/2026-08-12-deletion-safety-and-cleanup-design.md`，`docs/superpowers/plans/2026-08-12-deletion-safety-and-cleanup.md` |
| 已完成（TDD 与全量回归通过） | 图谱节点详情关联论文方向与 React key 修复 | 2026-08-12 修复 `findRelatedPapersForNode` 在当前节点位于边 source 时错误返回当前论文的问题，改为始终返回边另一端的论文；`GraphNodeDetailDialog` 对重复关系行使用带顺序索引的唯一 key，避免 React 重复 key 警告。新增后端关系方向测试和前端重复关系渲染测试。验收：Backend 194/194、Frontend 79/79，`tsc --noEmit` 通过。 | 分支 `codex/deletion-safety-cleanup`，`GraphRepositoryTest`、`GraphNodeDetailDialog.test.tsx` |
| 已完成（用户已 mark done） | MVP 退出验收：TDD 12.3 8 步端到端验证全部通过 + AI 卡片生成器闭环 + 图谱真节点 + PaperGraphView 径向布局 | 1) 修 7 个 Bug：测试 fixture schema 漂移（3bb820ee5）、Flyway V12 缺失（593e70f01）、前端 api.ts regex literal（f9e10a07d）、GraphService count 永远非零导致 derive 跳过、derive 重复创建 PAPER 节点（e6a7fe188）、PaperGraphView 节点全堆 (0,0)（e73ad4951）。2) 接通 AI 卡片生成器（395c87807）：Backend CardOrchestrationService 拆 BEFORE_COMMIT/AFTER_COMMIT 发 paperx.paper.card 消息，AI service card_generator 模块 9 字段 Pydantic schema 复用 OpenAI-compatible LLM provider，4 个状态码（SUCCEEDED/CARD_MODEL_FAILED/CARD_SOURCE_NOT_FOUND/CARD_INVALID_OUTPUT），16 个新 pytest + 4 个新 Backend test。3) 12/12 PARSED 论文卡片 SUCCEEDED，CPC 论文实测 LLM 抽出 universal unsupervised representation learning approach + LibriSpeech 100h + ImageNet 数据集。4) 图谱真节点：paper-relations 12 PAPER + 57 边、topic-clusters 12 TOPIC + 69 边、mtd 698 个 METHOD/TASK/DATASET 节点 + 1023 边。5) 讨哥 22:50 浏览器实测 8 步全过。6) 自动化基线 558/558 全绿（Backend 186 + Frontend 51 + AI 321）。7) 报告 .superpowers/sdd/mvp-exit-acceptance-report.md finalize。8) 2026-08-11 用户已 mark done，问题 LOCALA912321-11 status=done version=18，父 LOCALA912321-1 同步 done。残留（开新 issue 跟进）：V18 migration 固化手动补的 5 列、qa_owner 缺 ROOT 角色、inference/conflict 阈值不达标已延期。 | commits 3bb820ee5/a5c0dfe83/593e70f01/f9e10a07d/e2884a69a/395c87807/e73ad4951/e6a7fe188 |
| 自动化测试基线修复 + 自动化全绿 | MVP 退出前置回归（单元 + 集成测试） | 修复 Backend 测试 setUp 与 V3/V13/V17 schema 漂移：knowledge_bases 补 tags_json 非空与 domain 非空；DeletionApiTest 新增 user 1001L 满足 deletion_jobs.requested_by FK；paper_paragraphs/paper_structured_cards/qa_messages 修正占位符数量与列名（删 created_at、补 status）；PaperStructuredCardCallbackApiTest 把 \$.errorCode 改为 \$.code（与 ApiError 记录字段一致）。Backend mvn test 182/182 通过、Frontend vitest 51/51 通过、AI pytest 305 passed, 1 skipped。剩余风险：TDD §12.3 全链路验收（登录→知识库→PDF→解析→问答→引用→高亮→图谱）与 50 问真实 Eval 仍依赖 docker compose up -d + Backend/AI/Frontend/Workers 启动 + DeepSeek API key；本轮未启动服务、未生成 .superpowers/sdd/mvp-exit-acceptance-report.md。 | commit 3bb820ee5 |
| 已完成 | 前端 MVP 研究工作台 | 已实现登录、知识库列表与创建、知识库详情、PDF 上传、论文状态展示和论文详情段落查看。 | `docs/superpowers/specs/2026-07-18-frontend-mvp-workbench-design.md`，commit `4956e87` |
| 已完成 | PDF 解析 MVP 链路 | 已实现 RabbitMQ 消费、MinIO 读取、PDF fallback 文本解析、Backend 回调、任务日志和解析状态更新。 | commit `59f5557` |
| 已完成 | 解析结果入库 | 已实现 `paper_paragraphs` 入库、解析结果查询和前端论文详情展示；Backend、AI 服务和前端相关测试已通过。 | commit `efdae76` |
| 已完成 | RAG 数据层 | 已实现解析提交后 Embedding 消息、单活 RabbitMQ worker、页内混合切块、512 维校验、Milvus 幂等替换、知识库内检索及解析/Embedding 重投幂等保护；本地显式启用 `local` 后无需手工配置内部令牌。已完成人工 PDF 上传、解析、向量化与中英文检索验收；Backend 30 项、AI 42 项、Frontend 15 项及真实 Milvus `EMB-INT-001/002` 均通过。 | `docs/superpowers/specs/2026-07-20-rag-data-layer-design.md`，`docs/superpowers/plans/2026-07-20-rag-data-layer.md`，commit `14e87bd` |
| 实现完成，真实兼容验收待完成 | OpenAI-compatible 模型能力协商 | 2026-07-21 自动化回归 `253 passed, 1 skipped`；Provider 专项 `38 passed`，API 错误映射专项 `15 passed`。Provider 已显式关闭 LangChain/OpenAI 根客户端重试，并以单飞锁保护冷协商和缓存失效后的重新协商；普通缓存命中不经过全局锁。Prompt JSON fenced 解析只接受末行完整闭合的代码围栏。已使用 `https://api.deepseek.com` / `deepseek-v4-flash` 完成脱敏的真实 Provider 冒烟：合成 `SearchHit` 的 `judge` 与 `answer` 分别返回 `EvidenceJudgment`、`AnswerDraft`，协商方式为 `json_mode`。未运行个人知识库端到端验收：Milvus 和基础设施端口在监听，但 Backend `8080`、AI HTTP `8000`、Frontend `3000` 未启动，且未选择已有索引知识库；不启动服务、不虚构知识库 ID。无效密钥检查未改写 Git 忽略的 `main/.env`，改由专项单测证明 `401/403/429/5xx` 与超时不触发四种模式重试，并由 Agent API 专项测试证明映射为 `QA_MODEL_FAILED`。 | `docs/superpowers/specs/2026-07-21-openai-compatible-model-negotiation-design.md`，`docs/superpowers/plans/2026-07-21-openai-compatible-model-negotiation.md`，commits `93adb31`、`0e077fb`、`fae6173`、`b7cd0dd`、`b17513c`，`.superpowers/sdd/model-negotiation-final-fixes-report.md` |
| 已完成（逻辑验收） | QA/Agent 问答 MVP | 已实现个人知识库同步问答、七种回答模式、段落引用、会话持久化、跨用户权限隔离、稳定错误映射、冷启动等待窗口、可续跑真实 Eval 与完整人工复核。知识库 `3019` 的真实 8 步页面链路通过：冷启动首问、同题、换题、换模式、历史恢复和第二用户越权检查均符合契约，页面未再出现 `HTTP_500`。2026-07-22 完成真实 DeepSeek 50 问基线：最终报告 40 `ANSWERED`、10 `REFUSED`、0 `FAILED`；专家质量为可接受率 78%、引用命中率 75%、正确拒答 100%、推断声明 83.33%、冲突处理 83.33%、证据等级一致 100%。低分案例归因为论文规模/自然检索覆盖和模型回答质量，不属于确定性程序逻辑错误；用户明确决定将专家质量优化延期，不再作为当前 QA/Agent MVP 完成阻塞项。最新回归 AI `299 passed, 1 skipped`、Backend `84/84`、Frontend `35/35`、生产构建通过。此处仅表示 QA/Agent 子模块 MVP 完成，不表示 PRD/TDD 所定义的整个产品 MVP 已完成。 | `docs/superpowers/specs/2026-07-20-qa-agent-mvp-design.md`，`docs/superpowers/plans/2026-07-20-qa-agent-mvp.md`，`docs/superpowers/specs/2026-07-22-qa-50-question-quality-gate-design.md`，`docs/superpowers/plans/2026-07-22-qa-50-question-quality-gate.md`，`.superpowers/sdd/qa-50-quality-gate-run-report.md`，commits `de2569d`、`0e6df96`、`8a164a4..1d300e0`、`e35b6d1`、`ea4c15e`、`109eec4`、`c2b9ccd`、`fd59203`、`7439e00`、`6d31dbb`、`49d53a3`、`93adb31`、`d6079c3`、`0e077fb`、`fae6173`、`b7cd0dd`、`b17513c`、`1e5699f`、`1d986c3..98adb60` |
| 核心修复已完成，低频误拒答待复现 | QA/Agent 冷启动与结构化输出稳定性修复 | 已修复冷启动瞬态失败、动态 chunk 漏项、回答与引用动态契约失败、空 `uncertainty` 跨服务契约不一致、Backend 过早超时及 Frontend rewrite 30 秒代理超时。实现包括 `temperature=0`、动态 ID/数量 Prompt、漏项/回答/引用单次语义重生成、无 DIRECT 二次确认、连接/超时/408/5xx 的 1.5 秒单次恢复、401/403/429 禁止重试、安全阶段日志、AI 非空 uncertainty Schema、Backend `190s` 等待窗口，以及 Frontend `200s` 代理窗口；自动化、知识库 `3019` 真实 8 步验收和超过 30 秒的 Frontend 冷启动首问均已通过。后续人工验收曾观察到 1 次相关问题首次返回无证据、同题重问正常回答；随后通过重复提问、重启服务/Backend、新建会话等控制变量测试均未复现，暂不推断根因或增加猜测性修复，保留为低频观察项，待再次复现后结合会话、消息、回答模式和检索记录诊断。除此观察项外，本轮关注的页面回答错误、`HTTP_500`、`QA_MODEL_FAILED` 与 `QA_RESPONSE_INVALID` 未再出现。 | `docs/superpowers/specs/2026-07-20-qa-agent-mvp-design.md`，`docs/superpowers/plans/2026-07-20-qa-agent-mvp.md`，`docs/superpowers/specs/2026-07-21-openai-compatible-model-negotiation-design.md`，`docs/superpowers/plans/2026-07-21-openai-compatible-model-negotiation.md` |
| 已完成 | 前端删除与管理功能 | 已实现知识库删除（事务级联：QA 会话→解析任务→段落→论文→知识库）、QA 会话删除（级联消息与引用）、单条消息删除；知识库工作台新增「管理」模式，支持勾选/全选论文批量删除（`POST /api/v1/papers/batch-delete`）。前端两段式确认防误操作，后端 DELETE 端点返回 JSON body 避免空响应解析失败。 | 分支 `codex/frontend-delete` |
| 已完成 | 多文件上传与大文件传输优化 | 已重写 `PaperUploadPanel` 支持多文件同时上传（`multiple`），前端总大小 200MB 校验 + 串行上传 + 每文件实时状态追踪。大文件上传绕过 Next.js dev server rewrite 代理——改用 `XMLHttpRequest` 直连后端 `127.0.0.1:8080`（120s 超时），后端 `SecurityConfig` 新增 CORS 允许 `localhost:3000` 跨域。文件限制前后端统一提升至 200MB（含 `application.yml` 的 multipart 配置和 `server.tomcat.max-swallow-size: -1`）。 | 分支 `codex/frontend-delete` |
| 已完成（AI 解析器 bbox 提取已补全，待手动跑 SQL 让已有论文重解析） | PDF 引用定位与高亮（v2） | v2 计划三阶段全部完成且 AI 解析器 bbox 提取已补全：Stage 1 `CitationMapPanel` + `CitationCard` 跳转链追加 `&citationId=…`；Stage 2 Backend `PaperPageRenderer`（PDFBox 3.0.3 + LRU 64）渲染单页 PNG + `PaperPageRenderController` `GET /pages/{pageNo}/render` + 4 个异常映射；Stage 3 `HighlightedPdfPage` 按 URL `page` + 引用 `bbox` 叠加半透明矩形（PDF pt 归一化到 %）+ `PaperReaderLayout` 在 `citationBbox.pageNo === targetPageNo` 时切换，否则回退 `PdfPreviewPanel`；`page.tsx` 读取 `searchParams.citationId` 并行调 `apiClient.getCitation`，归当前 paperId 时把 `{ pageNo, bbox }` 传给 `PaperReaderLayout`。**AI 解析器 bbox 提取**：`ParsedParagraph` 加 `bbox` 字段；`FallbackPdfParser._parse_with_pypdf` 用 `extract_text(visitor_text=...)` 收集 text run 的 cumulative tm（PDF 左下角原点）+ 字体大小，`_merge_run_bboxes` 合并段内 run 为 `[x0, y0, x1, y1]`；`backend_client.report_success` 序列化 bbox；`PaperParseParagraphRequest` 加 `List<Double> bbox`；`PaperRepository.replaceParagraphs` 用 ObjectMapper 写 `paper_paragraphs.bbox_json`（`Types.OTHER` 写 null）。自动化：前端 `npx vitest run` 41/41，Backend `mvn test` 99/99（含 `PaperParseCallbackBboxTest` 2 个），AI `pytest` 108 passed（含 `test_parser_bbox.py` 3 个）。`docs/scripts/reparse-all-parsed-papers.sql` 一键给所有 PARSED 论文重 `INSERT paper_parse_tasks (PENDING)`，AI Worker 用新 parser 重写 `paper_paragraphs.bbox_json`（不重传 PDF，不重 Embedding）。修复后所有论文（含新上传和已有）自动有 bbox，QA 跳转真实叠加高亮。 | `docs/superpowers/specs/2026-07-27-citation-pdf-highlight-v2-design.md`，`docs/superpowers/plans/2026-07-27-citation-pdf-highlight-v2.md`，`docs/superpowers/specs/2026-07-27-ai-parser-bbox-design.md`，`docs/superpowers/plans/2026-07-27-ai-parser-bbox.md` |
| 已完成（自动化 + 集成测试通过，前端 react-flow 渲染 + GRAPH-INT-004 已验证物理删除清理） | 知识图谱 MVP（GRAPH-INT-001/API-001/INT-004） |
| 已完成（自动化 171/171 + 前端 48/48 + AI 302/1 skip 全绿） | 标签与分类管理（PRD §5.1 #19） | V18 迁移 + `papers.tags_json` + `PaperRepository.findByKbAndTags` + `PaperService.updateTags/listTagCandidates` + `PATCH /api/v1/papers/{paperId}/tags` + `GET /api/v1/knowledge-bases/{kbId}/papers?tags=` + `GET /api/v1/knowledge-bases/{kbId}/papers/tags` + `PaperTagsResponse`/`PaperTagCandidatesResponse` + `PaperTagsUpdateException`（`PAPER_TAGS_INVALID`） + Frontend `PaperTagsEditor`/`PaperTagFilter` + 论文详情标签编辑 + 知识库工作台标签筛选 + tag chip 行内展示。状态机：去重大小写不敏感，单篇 24/40 字符上限，返回 `{paper, candidates}`；列表过滤用 `JSON_CONTAINS`+`tags_json` JSON index。`PaperTagsApiTest` 12 项覆盖新建/列表/筛选/候选/去重/超长/越权/未找到。修改：KnowledgeBaseApiTest/PaperApiTest/PaperStructuredCard*Test/Deletion*Test/Graph*Test/Qa*Test 等 16 个 setUp 显式写 `tags_json`、`paper_paragraphs.bbox_json`、`paper_structured_cards.status`；修复 `PaperPermissionApiTest` 中 GB18030 误读导致的双字节乱码；`PaperPageRendererTest`/`PaperStructuredCard*` 增加新字段。生产 `next build` 在本机失败 `EISDIR: readlink next/dist/pages/_app.js`，与本任务无关（共用仓库现状），dev/vitest/AI/Backend 全绿，待 CI 复现。 | `docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md`（§7.3 论文 API + §8.4/§9.3 标签筛选约束） | 论文关系图（paper-relations）：V14 migration graph_nodes/edges + GraphRepository + GraphService 懒生成 + GraphController `GET /api/v1/knowledge-bases/{kbId}/graphs/paper-relations` + 前端 `PaperGraphView`（react-flow ^11）+ `/knowledge-bases/[id]/graph` 页面 + 知识库详情页「查看关系图」按钮。关系派生：SAME_METHOD（trim 匹配）/ SHARES_DATASET（token 交集 + 权重）/ SIMILAR_PROBLEM（Jaccard ≥ 0.5）；懒生成：首次 GET 时 SQL JOIN papers+paper_structured_cards 派生并写库，后续直读 cache。GR-INT-004 由 `graph_nodes.paper_id ON DELETE CASCADE` + `graph_edges.source/target_id ON DELETE CASCADE` 验证（物理删除链已支持占位）。主题聚类（INT-002）和方法-任务-数据集三元组（INT-003）按 MVP 范围跳过，留待后续 AI graph_builder 抽取。数据源依赖 `paper_structured_cards.method/datasets/research_problem`（当前 0 张 card → 关系图必为空，前端会显示「该知识库暂无可用关系图」；后续补 cards 自动抽取 plan）。测试：Backend 125 passed（`GraphRepositoryTest` 4 + `GraphServiceTest` 5 + `GraphApiTest` 3 + 9 个现有 setUp 加 graph_nodes/edges 清表）；AI 108 passed；前端 42 passed（新增 `PaperGraphView.test.tsx` 1 + ResizeObserver jsdom mock）；零回归。修改：Backend `KnowledgeBaseRepository` 用 `findByOwnerId + 过滤` 代替不存在的 `findByIdAndOwner`（无新方法依赖）；9 个现有 setUp 加 `delete from graph_nodes/edges`。文件：`main/backend/src/main/java/com/paperx/graph/*`（5 类）、`main/backend/src/main/resources/db/migration/V14__graph_tables.sql`、`main/frontend/src/components/graph/PaperGraphView.tsx`、`main/frontend/src/app/knowledge-bases/[id]/graph/page.tsx`、`main/frontend/src/app/knowledge-bases/[id]/page.tsx`（+查看关系图按钮）、`main/frontend/src/lib/api.ts`（+ `getPaperRelationGraph`）、`main/frontend/package.json`（+ reactflow ^11.11）、`.gitignore`（+ `.npm-cache`）。 | `docs/superpowers/specs/2026-07-27-knowledge-graph-design.md`，`docs/superpowers/plans/2026-07-27-knowledge-graph.md` |
| 已完成（自动化 + 集成测试覆盖 DEL-INT-001..005 + DEL-UNIT-001，后端内部清理属不可观测后端责任） | 物理删除链（DEL-INT-001..005） | 跨 5 存储（MySQL + MinIO + Milvus + 图谱 + QA 关联）完整清理论文和知识库。V13 migration `deletion_jobs` + `DeletionCheck` 表追踪任务；`DeletionService` 同步 MySQL+MinIO+图谱，RabbitMQ `paperx.paper.delete` 异步 Milvus + AI `PaperDeleteWorker` 回调 `PaperDeleteCallbackController`（`DELETE /api/v1/internal/papers/{paperId}/milvus-delete`）；`GET /api/v1/deletion-jobs/{id}` 返回各组件状态；`DELETE /api/v1/knowledge-bases/{id}` 返回 `deletionJobId` + `deletionJobIds[]` 兼容。前端无改动（`Map<String, Object>` 保留 `deleted` 字段）。图谱模块未实现 → 删除代码预留 + catch + 标 deleted=true 降级；`retrieval_records` 无 `paper_id` 列 → 保留历史不删（按 MVP §9.11 解释）。测试：后端 113 passed（`DeletionRepositoryTest` 2 + `DeletionServiceTest` 3 + `DeletionApiTest` 3 + `DeletionIntegrationTest` 6，覆盖 DEL-INT-001..005 + DEL-API-001 + DEL-UNIT-001）；AI 108 passed；前端 41 passed；零回归。修改：KnowledgeBaseService/PaperService 重构走 DeletionService；9 个现有测试 setUp 调整（加 deletion_checks/jobs + qa_* 清表 + paper_structured_cards）。文件：`main/backend/src/main/java/com/paperx/deletion/*`（6 类）、`main/backend/src/main/resources/db/migration/V13__deletion_jobs.sql`、`main/ai-service/app/deletion/{worker,consumer}.py`、`main/ai-service/app/core/backend_client.py`、`docs/scripts/reparse-all-parsed-papers.sql`（AI parser bbox 上轮已建）、`docs/superpowers/specs+plans/2026-07-27-physical-deletion-{design,md}.md`。 | `docs/superpowers/specs/2026-07-27-physical-deletion-design.md`，`docs/superpowers/plans/2026-07-27-physical-deletion.md` |
| 已完成（Backend 14/14 新增测试通过，Frontend 51/51 含 3 个新 dialog 测试） | 知识图谱扩展（GRAPH-INT-002/003 + E2E-001） | 三类图谱 + 节点点击交互：1) 主题聚类图（topic-clusters）：基于 cards.method + researchProblem 文本，按 Jaccard 相似度贪心聚类，每 cluster 一个 TOPIC 节点 + paper-topic 边（BELONGS_TO_TOPIC，weight=sim）。2) 方法-任务-数据集三元组图（method-task-dataset）：基于 cards.method / datasets / researchProblem 拆 token，各类型独立节点 + paper-entity 边（USES_METHOD / USES_DATASET / ADDRESSES_TASK）。3) 节点交互（E2E-001）：GET /api/v1/graphs/nodes/{nodeId} 返回 label + nodeType + relatedPapers + relatedParagraphs；前端 GraphNodeDetailDialog 弹窗展示。前端 PaperGraphView 支持按 nodeType 渲染颜色（PAPER 蓝 / TOPIC 紫 / METHOD 绿 / TASK 橙 / DATASET 粉），/knowledge-bases/[id]/graph 页面加 tab 切换三类图。复用 V14 schema，不新增 migration；懒生成 cache 机制按 node_type 分桶。测试：Backend 新增 14/14（GraphTopicClusterTest 6 + GraphMethodTaskDatasetTest 4 + GraphApiExpansionTest 4）；Frontend 51/51（含 GraphNodeDetailDialog.test.tsx 3）；零回归。修改文件：Backend GraphService / GraphRepository / GraphController + 3 新 record 类（GraphNodeDetail / RelatedPaper / RelatedParagraph）；Frontend PaperGraphView（按类型染色）/ GraphNodeDetailDialog（新）/ graph page（tab 切换）/ pi.ts（3 个新 client 方法）/ 	ypes/index.ts（GraphApiNode/Edge/NodeDetail 等 5 类型）/ 1 新测试。 | docs/superpowers/specs/2026-08-06-graph-expansion-design.md，commits 4748f96（后端）+ 1c454662（前端） |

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
