# PaperX 前端 MVP 研究工作台设计

日期：2026-07-18

## 背景

PaperX 是一个科研助手 MVP，用于把论文组织到知识库中，解析 PDF，并在后续基于论文证据进行问答。根据项目 TDD，前端技术栈固定为 Next.js、React 和 TypeScript，代码必须放在 `main/frontend` 下。

第一版前端设计聚焦 MVP 主链路：

1. 登录。
2. 查看个人知识库。
3. 创建知识库。
4. 进入单个知识库工作台。
5. 勾选版权确认后上传 PDF。
6. 查看上传与解析状态。
7. 从知识库上下文进入未来问答流程。

本设计不把首屏做成营销首页。产品进入点就是研究工作台。

## 当前实现状态

前端目前只有最小页面：

- `/login`
- `/dashboard`
- `/knowledge-bases`
- `/papers`
- `/admin`

后端目前已支持 MVP 主链路的前半段：

- `POST /api/v1/auth/login`
- `GET /api/v1/knowledge-bases`
- `POST /api/v1/knowledge-bases`
- `GET /api/v1/knowledge-bases/{kbId}/papers`
- `POST /api/v1/knowledge-bases/{kbId}/papers`
- `POST /api/v1/internal/paper-parse-tasks/{taskId}/callback`

QA、引用、图谱和后台管理还没有形成完整前端目标，所以第一版前端只提供稳定入口，不假装这些流程已经完成。

## 选定方案

采用“研究项目工作台”模型。

知识库是产品的核心对象。每个知识库代表一个研究项目或一个聚焦的文献集合。登录后的第一屏是“我的研究库”，不是泛泛的 Dashboard。用户在这里创建或选择知识库，然后进入该知识库的详情工作台。

这个方案比“论文优先”或“问答优先”更适合当前 TDD 和后端状态：

- 直接支撑 `FE-E2E-001`、`FE-E2E-002`、`FE-E2E-003` 和 `PAPER-E2E-001`。
- QA、引用和图谱入口都能自然挂在明确的知识库上下文下。
- 可以基于现有后端 API 增量实现。

## 视觉方向

PaperX 应该像一个安静、可靠的科研工具。界面需要足够紧凑，适合每天重复使用，但不能显得压迫。

设计 token 方向：

- 背景：`#F7F6F2`，接近纸张的底色。
- 主文字：`#1F2933`，柔和墨色。
- 主操作：`#1F6F5B`，克制的批注绿。
- 解析中状态：`#B7791F`。
- 成功状态：`#2F855A`。
- 失败状态：`#C53030`。
- 分割线和边框：`#D8D4C8`。

布局方向：

- 使用左侧导航、顶部上下文栏和主工作区组成应用壳。
- 已登录页面不做营销式 hero。
- 卡片只用于知识库、论文等重复条目，不把页面区域做成层层嵌套的卡片。
- 优先使用紧凑表格或列表，而不是大块装饰性面板。
- UI 文案使用直接的产品语言，例如“创建知识库”“上传 PDF”“解析中”“已解析”“解析失败”。

主要视觉尝试是“纸张与批注”的研究语境：温和纸色底、紧凑墨色内容、绿色批注式操作。这样能让 PaperX 有科研工具身份，而不是落入通用 AI Dashboard 风格。

## 路由

### `/login`

目的：完成认证并进入 MVP 主链路。

行为：

- 展示用户名和密码字段。
- 提交到 `POST /api/v1/auth/login`。
- 保存 `accessToken` 供后续 API 调用。
- 登录成功后跳转到 `/knowledge-bases`。
- 遇到 `AUTH_INVALID_CREDENTIALS` 时展示明确的登录错误。

TDD 对应：

- `AUTH-E2E-001`

### `/knowledge-bases`

目的：展示用户个人研究库，并提供创建知识库流程。

行为：

- 携带 bearer token 调用 `GET /api/v1/knowledge-bases`。
- 只展示当前用户自己的知识库。
- 空状态引导用户创建第一个知识库。
- 创建知识库时字段对齐 TDD 契约：
  - `name`
  - `researchArea`
  - `description`
  - `tags`
  - `visibility`
  - `domain`
- 创建成功后刷新列表，并展示新知识库。
- 选择知识库后进入 `/knowledge-bases/[id]`。

TDD 对应：

- `FE-E2E-001`
- `FE-E2E-002`
- `KB-API-001`

### `/knowledge-bases/[id]`

目的：作为单个知识库的主研究工作台。

结构：

- 头部：知识库名称、研究方向、标签、论文数量和解析状态摘要。
- 论文管理区：上传面板、论文列表、解析状态筛选。
- 研究行动区：问答入口、最近上传状态，以及后续功能的未就绪状态。

论文上传行为：

1. 用户选择 PDF。
2. 前端拦截非 PDF 文件。
3. 用户必须勾选版权确认。
4. 使用 `multipart/form-data` 提交到 `POST /api/v1/knowledge-bases/{kbId}/papers`。
5. 成功后刷新论文列表。
6. 对 `PROCESSING` 状态的论文进行轻量轮询刷新。

论文列表行为：

- 调用 `GET /api/v1/knowledge-bases/{kbId}/papers`。
- 展示文件名或标题、文件大小、创建时间和状态。
- 状态徽标包含：
  - `PROCESSING`
  - `PARSED`
  - `FAILED`
- 失败论文展示稳定的错误入口。后端后续返回错误码时，前端直接展示该错误码。

问答入口行为：

- 展示稳定的“询问这个知识库”入口。
- 如果 QA API 尚未实现，则展示禁用或未就绪状态。
- 组件边界为后续 `QA-E2E-001` 保留。

TDD 对应：

- `FE-E2E-003`
- `PAPER-E2E-001`
- `PAPER-E2E-002`
- `FE-UNIT-002`

### `/papers/[id]`

目的：为未来论文详情页预留路径。

第一版：

- 从论文列表提供简单跳转目标。
- 如果论文详情 API 尚不可用，则展示未就绪状态。

后续版本：

- PDF 查看器。
- 阅读卡片。
- 摘要、方法、实验表格、局限性。
- 引用高亮。

后续 TDD 对应：

- `FE-E2E-004`
- `CITE-E2E-001`
- `CITE-E2E-002`

### `/dashboard`

目的：避免和主产品首页重复。

行为：

- 重定向到 `/knowledge-bases`，或作为极简别名页。

### `/admin`

目的：保留后台管理路由，但不纳入第一阶段核心范围。

行为：

- 在后台 API 实现前，展示未就绪状态或受限外壳。

## 组件边界

组件放在 `main/frontend/src/components` 下，并遵守项目目录规范。

首批组件：

- `auth/LoginForm`
- `knowledge-base/KnowledgeBaseList`
- `knowledge-base/KnowledgeBaseCreateDialog`
- `knowledge-base/KnowledgeBaseSummary`
- `paper/PaperUploadPanel`
- `paper/PaperList`
- `paper/PaperStatusBadge`
- `qa/AskEntryPanel`

共享 client 和类型：

- `main/frontend/src/lib/api.ts`
- `main/frontend/src/lib/auth.ts`
- `main/frontend/src/types/index.ts`

API client 第一版只暴露当前已存在的后端能力：

- `login`
- `listKnowledgeBases`
- `createKnowledgeBase`
- `listPapers`
- `uploadPaper`

## 数据流

认证：

- `LoginForm` 调用 `login`。
- 返回的 `accessToken` 用于后续请求。
- 受保护页面在没有 token 时跳转到 `/login`。

知识库：

- `/knowledge-bases` 通过 `listKnowledgeBases` 加载。
- 创建流程调用 `createKnowledgeBase`，成功后刷新列表。

论文：

- `/knowledge-bases/[id]` 通过 `listPapers` 加载论文。
- 上传调用 `uploadPaper`。
- 上传成功后立即刷新列表。
- 如果存在 `PROCESSING` 论文，页面以适中间隔轮询；当没有处理中的论文时停止轮询。

## 错误处理

错误提示必须使用稳定的产品语言，并尽量保留后端错误码。

场景：

- 缺少 token：跳转到 `/login`。
- `AUTH_INVALID_CREDENTIALS`：展示登录错误。
- 非 PDF 文件：上传前直接拦截。
- 未勾选版权确认：上传前直接拦截，同时兼容后端 `PAPER_COPYRIGHT_REQUIRED`。
- 上传失败：后端返回错误码时展示错误码。
- 未认证或无权限响应：根据状态跳转登录或展示无权限状态。
- 解析失败：论文列表展示 `FAILED`，并提供可见的原因入口。

## 测试计划

首批前端测试要匹配 TDD 编号，并聚焦 MVP 主链路。

E2E：

- `AUTH-E2E-001`：登录后跳转到 `/knowledge-bases`。
- `FE-E2E-001`：知识库页只展示当前用户自己的知识库。
- `FE-E2E-002`：创建知识库后，新知识库出现在页面中。
- `FE-E2E-003`：知识库详情展示论文列表、上传、统计和问答入口。
- `PAPER-E2E-001`：上传 PDF 后展示 `PROCESSING`，刷新后更新为成功或失败。

Unit：

- `FE-UNIT-002`：上传组件拦截非 PDF 文件。

延后：

- `FE-UNIT-001`：引用组件渲染等待 Citation API 和 UI 契约。
- `QA-E2E-001`：等待 QA API 实现。
- `FE-E2E-004`：等待论文详情和解析产物 API。

## 本设计的非目标

第一版前端设计不实现：

- 完整论文详情阅读卡片。
- PDF 渲染和 bbox 高亮。
- QA 回答渲染。
- 引用展开。
- 图谱可视化。
- 后台管理流程。
- 基于 WebSocket 的解析状态更新。
- 知识库公开访问行为。

这些能力仍属于产品方向，但应在对应后端/API 契约准备好后再设计和实现。

## 验收标准

设计可进入实现阶段的条件：

- 登录后的第一个受保护路由是 `/knowledge-bases`。
- 知识库保持为核心导航对象。
- 上传流程完成前端 PDF 校验和版权确认校验。
- 论文解析状态可见且可刷新。
- UI 暴露未来问答入口，但不 mock 已完成的 AI 行为。
- 第一批测试能直接映射到上文列出的 TDD 编号。
