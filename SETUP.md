# PaperX 本地开发环境配置

本文档是 PaperX 环境安装、依赖同步、服务启动和本地验收的唯一操作说明。以下命令以 Windows PowerShell 为例，并默认当前目录是项目根目录。

## 1. 前置软件

| 软件 | 版本或要求 | 用途 |
|---|---|---|
| Git | 稳定版 | 获取和提交代码 |
| Docker Desktop | 稳定版，启用 WSL 2 | 运行 MySQL、RabbitMQ、MinIO 和 Milvus |
| Java JDK | 21 | 运行 Spring Boot 后端 |
| Maven | 3.9+ | 安装后端依赖并运行测试 |
| Node.js | 22.13+（Node 22 LTS） | 运行 Next.js 前端与 `pdfjs-dist@6.1.200` |
| Conda | Anaconda 或 Miniconda | 隔离 AI 服务 Python 环境 |
| NVIDIA 驱动 | 支持 CUDA 13 | 本地 GPU 推理 |

检查命令：

```powershell
git --version
docker --version
docker compose version
java -version
mvn -version
node -v
npm -v
conda --version
nvidia-smi
```

## 2. 获取代码和环境变量

```powershell
git clone <仓库地址> paperX
cd paperX
Copy-Item main/.env.example main/.env
```

`main/.env` 会被 Docker Compose 自动读取，用于 MySQL、RabbitMQ、MinIO 和 Milvus；AI 服务还会自动读取其中以 `LLM_` 和 `QA_` 开头的 Agent 配置。手动启动的 Spring Boot 不会自动读取该文件。本地 profile 内置了一组仅供开发机使用的匹配服务令牌，因此不需要在每个终端手工维护令牌。

本地默认端口：

| 服务 | 端口 |
|---|---:|
| 前端 | 3000 |
| 后端 | 8080 |
| AI 服务 | 8000 |
| MySQL | 3307 |
| RabbitMQ | 5672 |
| RabbitMQ 管理页面 | 15672 |
| MinIO API | 9000 |
| MinIO 管理页面 | 9001 |
| Milvus | 19530 |

## 3. AI 服务环境和依赖

不要把 PaperX AI 依赖安装到 Conda `base`。首次配置时创建项目专用环境：

```powershell
conda create -n paperx-ai python=3.11 pip -y
conda activate paperx-ai
```

如不希望新终端自动进入 `base`，执行一次：

```powershell
conda config --set auto_activate_base false
```

RTX 4060 等 NVIDIA 显卡先从 PyTorch 官方 CUDA 软件源安装 GPU 版本：

```powershell
python -m pip install torch==2.11.0 --index-url https://download.pytorch.org/whl/cu130
```

再安装 PaperX AI 服务及其余依赖：

```powershell
cd main/ai-service
python -m pip install -e .
python -c "import pymupdf; print(pymupdf.__doc__)"
cd ../..
```

`main/ai-service/requirements.txt` 是 AI 依赖的唯一清单，`pyproject.toml` 会读取该文件，因此不要在两处重复维护依赖。

PDF 行级位置解析固定使用 `PyMuPDF==1.28.0`。它输出标准 PDF 用户空间中的逐行矩形，供 Backend 保存引用快照和前端动态高亮使用。

### PDF Advanced Parser (Docling)

2026-08-18 引入 Docling 作为科研论文 PDF 解析主路径。安装步骤：

```powershell
# 在 paperx-ai conda 环境里 pip install "docling>=2.0.0,<3.0" "pdfplumber>=0.11,<1.0"
python -m pip install "docling>=2.0.0,<3.0" "pdfplumber>=0.11,<1.0"
```

首次运行自动从 HuggingFace 拉取 docling-models 权重（约 500 MB）。如离线：

```powershell
python main/ai-service/scripts/download_docling_models.py
# 缓存到 ~/paperx-ai-models，CI 上传后即可离线
```

CPU/GPU 选择通过环境变量控制：

```powershell
$env:PAPERX_PARSER_DEVICE = "cpu"  # 默认；可选 cuda:0 / mps
```

依赖体积约 500 MB，单论文 100 页 CPU 解析时间 10–60 s，落在用户感知可接受区间。

依赖清单包含 `socksio`，用于支持 HTTPX 继承 `ALL_PROXY=socks5://...` 的本机代理环境；缺少该依赖时，模型客户端会在初始化阶段失败，尚未发出模型请求。

验证解释器、CUDA 和关键依赖：

```powershell
conda activate paperx-ai
python -c "import sys, torch; print(sys.executable); print(torch.__version__); print(torch.cuda.is_available()); print(torch.cuda.get_device_name(0) if torch.cuda.is_available() else 'CUDA unavailable')"
python -c "import sentence_transformers, pymilvus; print('Parser, embedding and retrieval dependencies OK')"
python -c "import langgraph, langchain_core, langchain_openai; print('Agent dependencies OK')"
```

正常情况下解释器路径包含 `envs\paperx-ai`，CUDA 可用性输出 `True`，并显示 NVIDIA 显卡名称。Embedding Worker 首次启动时会下载并缓存 BGE 模型，因此第一次处理论文会更慢。

拉取代码后如果 `requirements.txt` 发生变化，重新同步即可：

```powershell
conda activate paperx-ai
cd main/ai-service
python -m pip install -e .
cd ../..
```

## 4. 前端依赖

QA 工作区新增以下前端依赖：

- `react-markdown`：安全渲染回答 Markdown（不启用原始 HTML）。
- `remark-gfm`：支持回答中的 GFM 表格。
- `jsdom@^26.1.0`：Vitest 组件测试环境。
- `pdfjs-dist@6.1.200`：PDF.js 连续阅读与行级引用高亮。

PDF.js 主包与 Worker 必须来自同一份本地 `pdfjs-dist@6.1.200`。论文文件请求由 Backend 完成所有权校验，并支持完整 `200` 与单区间 `206` Range 响应；不可满足或多区间请求返回 `416`。不要把访问令牌写进 URL、日志或测试 fixture。

首次安装或 `package-lock.json` 更新后执行：

```powershell
cd main/frontend
npm install
npm run build
cd ../..
```

如需在未同步依赖的前端环境中安装锁定版本：

```powershell
cd main/frontend
npm install pdfjs-dist@6.1.200 --save-exact
cd ../..
```

## 5. 启动基础设施

确保 Docker Desktop 已启动，然后执行：

```powershell
cd main
docker compose up -d
docker compose ps
cd ..
```

基础设施包括 MySQL、RabbitMQ、MinIO 和 Milvus。RabbitMQ 管理页面为 `http://localhost:15672`，MinIO 管理页面为 `http://localhost:9001`；本地账号配置见 `main/.env`。

## 6. 启动全部服务

每个长期运行的进程使用一个独立 PowerShell 窗口。

### 后端

Backend 同步调用 Agent 时读取以下环境变量；超时使用 Spring `Duration` 格式：

```powershell
$env:AI_SERVICE_BASE_URL = "http://localhost:8000"
$env:AI_SERVICE_TIMEOUT = "190s"
```

```powershell
cd E:\paperX\main\backend
mvn spring-boot:run
```

后端裸启动默认使用 `local` profile；本地会自动使用 `paperx-local-development-token`，无需手动配置 `SPRING_PROFILES_ACTIVE` 或 `PAPERX_INTERNAL_TOKEN`。

### AI HTTP 服务

AI 服务启动时会自动读取 `main/.env` 中的 `LLM_BASE_URL`、`LLM_API_KEY`、`LLM_MODEL`、`LLM_TIMEOUT_SECONDS` 和 `QA_RETRIEVAL_TOP_K`，无需每次在 PowerShell 中设置变量；已经存在的环境变量仍会覆盖文件默认值。首次使用时复制 `main/.env.example` 为 `main/.env` 并填写模型配置即可。`main/.env` 已被 Git 忽略，不要把真实 API key 提交到 `.env.example`、源码或日志。

仅调用 `POST /api/v1/agent/answer` 时必须填写 `LLM_API_KEY` 和 `LLM_MODEL`；`/health`、PDF 解析、Embedding 与对应自动化测试不需要真实 LLM 凭据。`LLM_BASE_URL` 支持任意 OpenAI-compatible API，`QA_RETRIEVAL_TOP_K` 在本阶段保持为 `8`。

PaperX 只要求模型服务实现 OpenAI-compatible Chat Completions。AI 服务会依次尝试 `json_schema`、`function_calling`、`json_mode` 和普通 Prompt JSON，并在进程内缓存当前模型成功使用的方式。无需填写供应商类型或结构化模式。`401/403/429` 不会触发重复模型调用；连接错误、超时、`408` 和 `5xx` 只会在 1.5 秒后受控重试一次。模型结构化输出漏判检索 chunk 或违反回答动态契约时也只重生成一次，仍不合法则返回稳定错误码。Backend 的 `AI_SERVICE_TIMEOUT=190s` 用于给同步 Agent 的受控恢复留出时间，不代表每次请求都会等待 190 秒。Frontend 的 Next.js rewrite 代理窗口为 200 秒，必须长于 Backend 等待窗口；修改 `next.config.ts` 后需要重启 Frontend，避免 HF Embedding 模型首次加载超过 Next.js 默认 30 秒时页面提前显示 `HTTP_500`。

```powershell
conda activate paperx-ai
cd E:\paperX\main\ai-service
python -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

### QA 50 问真实质量门禁

真实门禁会调用 `.env` 配置的模型提供商，并将每题检索到的知识库内容随请求发送给该提供商。执行前应确认拥有相应论文的合法使用权限，并取得数据外发授权；不得在命令行参数、题集、日志或 Git 中记录 API Key。原始回答和引用定位只保存在 Git 已忽略的 `main/ai-service/eval-results/`，不得提交。

先运行真实 50 问；每完成一题都会原子写入报告，因此中断后用相同命令可继续未完成的题目。已记录的 `FAILED` 不会自动覆盖；仅在明确希望重跑失败题时追加 `--retry-failed`。

```powershell
conda activate paperx-ai
cd E:\paperX\main\ai-service
python -m app.eval.qa_runner fixtures/qa_eval_50_cases.json --live --knowledge-base-id 3019 --session-id-base 93019000 --output eval-results/qa-3019-<timestamp>-raw.json
```

完成逐题人工复核后，离线应用完整评分文件。该命令不会调用模型；只有 50 题评分完整且质量阈值全部通过才返回 `0`。

```powershell
python -m app.eval.qa_runner fixtures/qa_eval_50_cases.json --score-report eval-results/qa-3019-<timestamp>-raw.json --review-path eval-results/qa-3019-<timestamp>-review.json --output eval-results/qa-3019-<timestamp>-scored.json --require-quality-gate
```

### PDF 解析 Worker

```powershell
conda activate paperx-ai
cd E:\paperX\main\ai-service
python -m app.core.rabbitmq_worker
```

### Embedding Worker

```powershell
conda activate paperx-ai
cd E:\paperX\main\ai-service
python -m app.core.embedding_worker
```

### 删除 Worker

```powershell
conda activate paperx-ai
cd E:\paperX\main\ai-service
python -m app.deletion.consumer
```

### 前端

```powershell
cd E:\paperX\main\frontend
npm run dev
```

如果项目不在 `E:\paperX`，将以上绝对路径替换为实际项目路径。

## 7. 浏览器人工验收

### PDF.js 动态引用高亮

先按第 6 节启动 Backend、Frontend、PDF 解析 Worker 和 Embedding Worker，使用本地验收账号上传一篇包含多行正文、横向页和至少 100 页的合法测试 PDF。完成解析和向量化后，提问并点击引用中的“跳转到 PDF”，逐项检查：

1. 阅读器为连续滚动，目标引用自动滚动到对应页和第一条高亮；滚动离开再返回时，高亮仍贴合且占位高度不跳变。
2. 鼠标可以在 PDF Text Layer 中选择和复制正文；多行引用显示为逐行高亮，不合并成段落大矩形。
3. 依次检查 `50%`、`100%`、`150%`、`200%`，每档高亮都与原文行贴合。
4. 每个缩放档依次检查 `0°`、`90°`、`180°`、`270°`，并单独检查横向页。
5. 目标页之外不得出现引用高亮；翻到相邻页和远端页确认没有串页。
6. 在 100 页文档中从首页滚到中部再返回，确认只有可见页及相邻页保留有效 Canvas/Text Layer，离屏页释放后滚动高度不变。
7. 在浏览器 Network 面板确认 PDF Worker 从当前本地站点加载、没有 CDN 请求；论文文件请求携带鉴权头，并在按需读取时返回 `206`、准确的 `Content-Range` 和 `Accept-Ranges: bytes`。

确定性 Playwright 只证明路由、几何和资源生命周期，不等同于上述真实 PDF 人工视觉验收。截图和测试 PDF 只放在 Git 已忽略的 `test-results*` 目录，不提交用户论文或验收截图。

### 仅本地 QA 双用户准备

当前项目没有注册 API。仅在专用的本地开发数据库中，可用以下幂等 SQL 创建验收用的两个普通用户。两个账号的密码均为 `paperx-local-qa`；账号和密码只供 `local` 验收，不得复用到生产或共享环境。

PowerShell 的单引号 here-string 会保留 BCrypt hash 中的 `$`，不会将其展开为变量：

```powershell
cd E:\paperX\main
$sql = @'
INSERT INTO users (username, password_hash, status, paid_enabled, whitelist_enabled)
VALUES
  ('paperx_qa_owner', '$2a$10$HQynbzlY48ogtBdQ2jlheOvQ8H6hf8CxlzAGNUQwxl7LXQY1cvylm', 'ENABLED', TRUE, TRUE),
  ('paperx_qa_other', '$2a$10$HQynbzlY48ogtBdQ2jlheOvQ8H6hf8CxlzAGNUQwxl7LXQY1cvylm', 'ENABLED', TRUE, TRUE)
ON DUPLICATE KEY UPDATE
  password_hash = VALUES(password_hash),
  status = VALUES(status),
  paid_enabled = VALUES(paid_enabled),
  whitelist_enabled = VALUES(whitelist_enabled);
'@
$sql | docker compose exec -T mysql sh -lc 'mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE"'
cd ..
```

这两个账号不写入 `user_roles`。当前 `SecurityConfig` 对用户 API 的要求是 `authenticated`，没有角色限制，因此空角色集合可用于当前 QA 验收；`paid_enabled=TRUE` 仅用于与项目现有本地验收用户资料保持一致，当前上传和解析接口不基于该字段做授权判断。

1. 打开 `http://localhost:3000`。
2. 使用 `paperx_qa_owner` 登录。
3. 创建或打开知识库。
4. 上传一篇 PDF 论文。
5. 确认论文依次完成解析和向量化，并能打开论文详情查看段落。
6. 观察 PDF 解析 Worker 与 Embedding Worker 终端，确认没有异常退出。

### 个人知识库 QA 验收

先确认 MySQL、RabbitMQ、MinIO、Milvus、Backend、AI HTTP 服务、PDF 解析 Worker、Embedding Worker 和 Frontend 均已启动，并已为 Agent 进程设置真实 `LLM_API_KEY` 与 `LLM_MODEL`。本阶段只验收当前个人知识库，不检查或配置内置知识库兜底。前 7 步全部使用 `paperx_qa_owner` 创建数据；`paperx_qa_other` 不创建验收数据，仅用于第 8 步的 403/404 所有权隔离检查。

1. 上传并完成索引至少两篇具有重叠且相互冲突证据的论文。
2. 从 `/knowledge-bases/{kbId}/qa` 创建 QA 会话。
3. 提问一个事实问题，确认响应为 `ANSWERED` 且引用真实段落 ID。
4. 展开引用，确认文件名、页码、原文和段落定位均正确。
5. 提问一个与库内论文无关的问题，确认响应为 `REFUSED`、错误码为 `QA_EVIDENCE_NOT_FOUND` 且引用为空。
6. 分别使用 `table_compare`、`experiment_design` 和 `evidence_only`，确认表格结构、只基于库内数据集的建议和纯证据输出。
7. 重启浏览器后重新打开历史会话，确认消息从 MySQL 恢复。
8. 改用 `paperx_qa_other` 登录并访问 owner 的会话和引用，确认返回 403 或为避免泄露资源存在性而返回 404，且不得读取对方数据。

如果库内相关问题偶发返回无证据而同题重问正常，先不要反复改写问题。请记录发生时间、知识库 ID、会话/消息 ID、回答模式，并保留前后两次请求对应的 Backend 与 AI 日志；这些信息用于比较检索结果和 `judge` 判定。单次且无法通过重启服务、新建会话或重复提问复现的现象，记录为观察项，不应直接增加无限重试或放宽证据约束。

### 本地 QA 验收数据清理

先通过产品删除链清理知识库、论文及其 MySQL、MinIO、Milvus、图谱和问答关联数据，不要用 SQL 或存储控制台绕过删除任务。执行任何删除前，先做只读清点：

```powershell
cd E:\paperX\main
$inventorySql = @'
SELECT u.id, u.username, GROUP_CONCAT(r.code ORDER BY r.code) AS roles,
       COUNT(DISTINCT kb.id) AS knowledge_bases,
       COUNT(DISTINCT p.id) AS papers
FROM users u
LEFT JOIN user_roles ur ON ur.user_id = u.id
LEFT JOIN roles r ON r.id = ur.role_id
LEFT JOIN knowledge_bases kb ON kb.owner_id = u.id
LEFT JOIN papers p ON p.owner_id = u.id
GROUP BY u.id, u.username
ORDER BY u.id;
'@
$inventorySql | docker compose exec -T mysql sh -lc 'mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE"'
```

仅记录需要重建的用户名和角色；不要复制密码哈希、访问令牌或 API Key。随后通过 `POST /api/v1/auth/login` 登录，列出当前账号拥有的知识库，对每个知识库调用 `DELETE /api/v1/knowledge-bases/{id}`，并轮询返回的 `/api/v1/deletion-jobs/{jobId}`。只有任务为 `COMPLETED`、每个检查项 `deleted=true` 且 `errorMessage=null`，并确认 MySQL 业务计数为零、MinIO/Milvus 删除检查成功后，才进入卷重建。

> **警告：** 以下命令只允许用于已经清点且确认无需保留数据的 PaperX 本地测试 Compose 项目，会不可恢复地删除该项目的 MySQL、MinIO 和 Milvus 具名卷。执行前必须由用户明确确认目标。

```powershell
docker compose ls
docker compose config --services
docker compose down -v
docker compose up -d
docker compose ps
cd ..
```

Backend 启动并由 Flyway 重建空 schema 后，重新执行“仅本地 QA 双用户准备”中的 BCrypt SQL，并按清点结果恢复角色。最后通过正常登录 API 验证 `paperx_qa_owner` 返回非空访问/刷新令牌，但不得在终端报告或 Git 中保存令牌值。

本地服务入口：

- 前端：`http://localhost:3000`
- 后端：`http://localhost:8080`
- AI 健康检查：`http://localhost:8000/health`

如需在问答页面完成前直接验证检索，可从知识库页面 URL 获取知识库 ID，替换下面的 `3001` 后在 PowerShell 执行：

```powershell
$body = @{
    knowledgeBaseId = 3001
    query = "这篇论文使用了什么数据集？"
    topK = 5
} | ConvertTo-Json

Invoke-RestMethod `
    -Method Post `
    -Uri "http://127.0.0.1:8000/api/v1/retrieval/search" `
    -Headers @{ "X-PaperX-Internal-Token" = "paperx-local-development-token" } `
    -ContentType "application/json" `
    -Body $body
```

这里的固定令牌仅用于本地直接调试内部检索接口；正常网页登录、上传论文不需要手工输入令牌。非本地环境必须显式配置 `PAPERX_INTERNAL_TOKEN`，且后端与 AI 服务使用相同值。

## 8. 运行测试

后端：

```powershell
cd E:\paperX\main\backend
mvn test
```

仅验证 Backend Agent/Citation 合同、持久化与所有权隔离：

```powershell
cd E:\paperX\main\backend
mvn '-Dtest=AiAgentClientTest,QaMessageApiTest,QaResponseValidatorTest,CitationApiTest,QaSessionApiTest' test
```

AI 服务：

```powershell
conda activate paperx-ai
cd E:\paperX\main\ai-service
python -m pytest -q
```

前端：

```powershell
cd E:\paperX\main\frontend
npx vitest run
npx tsc --noEmit
npm run build
npx playwright test src/tests/e2e/pdf-citation-highlight.spec.ts
npm run test:e2e
```

## 9. 更新 AI 依赖

新增、删除或升级普通 Python 依赖时：

1. 修改 `main/ai-service/requirements.txt`。
2. 如果修改 PyTorch 版本，同时更新本文档中的 CUDA 安装命令。
3. 执行 `python -m pip install -e .` 同步当前 `paperx-ai` 环境。
4. 运行 AI 服务测试和 GPU 验证命令。

## 10. 停止环境

前端、后端、AI API 和 Worker 在对应终端按 `Ctrl+C` 停止。停止 Docker 基础设施：

```powershell
cd E:\paperX\main
docker compose down
```

`docker compose down` 不会删除具名数据卷。不要使用 `docker compose down -v`，除非明确需要清空本地数据。

## 11. 常见问题

### `ModuleNotFoundError: sentence_transformers`

通常是启动 Worker 时没有进入 `paperx-ai`，或拉取代码后没有同步依赖：

```powershell
conda activate paperx-ai
cd E:\paperX\main\ai-service
python -m pip install -e .
```

### `torch.cuda.is_available()` 返回 `False`

确认当前解释器属于 `paperx-ai`，再检查 `nvidia-smi` 是否正常。若安装过 CPU 版 PyTorch，重新执行本文档中的 CUDA 版 PyTorch 安装命令。

### PowerShell 无法执行 Conda 激活脚本

```powershell
Set-ExecutionPolicy -Scope CurrentUser RemoteSigned
conda init powershell
```

关闭并重新打开 PowerShell 后再执行 `conda activate paperx-ai`。

### 端口被占用

先检查占用进程，不要随意修改单个服务端口。确需调整时，应同步修改 `main/.env`、`main/docker-compose.yml` 和相关应用配置。
