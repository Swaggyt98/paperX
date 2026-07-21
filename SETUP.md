# PaperX 本地开发环境配置

本文档是 PaperX 环境安装、依赖同步、服务启动和本地验收的唯一操作说明。以下命令以 Windows PowerShell 为例，并默认当前目录是项目根目录。

## 1. 前置软件

| 软件 | 版本或要求 | 用途 |
|---|---|---|
| Git | 稳定版 | 获取和提交代码 |
| Docker Desktop | 稳定版，启用 WSL 2 | 运行 MySQL、RabbitMQ、MinIO 和 Milvus |
| Java JDK | 21 | 运行 Spring Boot 后端 |
| Maven | 3.9+ | 安装后端依赖并运行测试 |
| Node.js | 22 LTS | 运行 Next.js 前端 |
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

`main/.env` 只会被 Docker Compose 自动读取，用于 MySQL、RabbitMQ、MinIO 和 Milvus。手动启动的 Spring Boot 与 Python 进程不会自动读取该文件；下面的启动命令会分别显式声明 `local` 环境。本地 profile 内置了一组仅供开发机使用的匹配服务令牌，因此不需要在每个终端手工维护令牌。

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
cd ../..
```

`main/ai-service/requirements.txt` 是 AI 依赖的唯一清单，`pyproject.toml` 会读取该文件，因此不要在两处重复维护依赖。

验证解释器、CUDA 和关键依赖：

```powershell
conda activate paperx-ai
python -c "import sys, torch; print(sys.executable); print(torch.__version__); print(torch.cuda.is_available()); print(torch.cuda.get_device_name(0) if torch.cuda.is_available() else 'CUDA unavailable')"
python -c "import sentence_transformers, pymilvus, langgraph, langchain_core, langchain_openai; print('AI dependencies OK')"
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
- `jsdom@^26.1.0`：Vitest 组件测试环境。项目当前支持的工作区 Node.js 是 `22.11`；jsdom 29 要求 Node.js `^22.13.0` 且在当前环境无法运行，因此固定使用兼容的 jsdom 26，不要单独升级到 29。

首次安装或 `package-lock.json` 更新后执行：

```powershell
cd main/frontend
npm install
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
$env:AI_SERVICE_TIMEOUT = "65s"
```

```powershell
cd E:\paperX\main\backend
$env:SPRING_PROFILES_ACTIVE = "local"
mvn spring-boot:run
```

### AI HTTP 服务

```powershell
conda activate paperx-ai
cd E:\paperX\main\ai-service
$env:APP_ENV = "local"
python -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

### PDF 解析 Worker

```powershell
conda activate paperx-ai
cd E:\paperX\main\ai-service
$env:APP_ENV = "local"
python -m app.core.rabbitmq_worker
```

### Embedding Worker

```powershell
conda activate paperx-ai
cd E:\paperX\main\ai-service
$env:APP_ENV = "local"
python -m app.core.embedding_worker
```

### 前端

```powershell
cd E:\paperX\main\frontend
npm run dev
```

如果项目不在 `E:\paperX`，将以上绝对路径替换为实际项目路径。

## 7. 浏览器人工验收

1. 打开 `http://localhost:3000`。
2. 使用测试用户登录。
3. 创建或打开知识库。
4. 上传一篇 PDF 论文。
5. 确认论文依次完成解析和向量化，并能打开论文详情查看段落。
6. 观察 PDF 解析 Worker 与 Embedding Worker 终端，确认没有异常退出。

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
npm run test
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
