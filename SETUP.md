# PaperX 本地开发环境配置说明

这个文件用于解决一个问题：

从 GitHub 把项目下载到一台新电脑后，应该安装什么、检查什么、怎么启动项目。

## 1. 需要提前安装的软件

先在电脑上安装下面这些东西。

| 软件 | 建议版本 | 用途 |
|---|---:|---|
| Git | 最新稳定版 | 下载代码、提交代码、推送到 GitHub |
| Docker Desktop | 最新稳定版 | 本地启动 MySQL、RabbitMQ、MinIO、Milvus |
| WSL 2 | 最新稳定版 | Windows 上 Docker Desktop 需要用 |
| Java JDK | 21 | 运行 Java Spring Boot 后端 |
| Maven | 3.9 或以上 | 管理后端依赖、运行后端测试 |
| Node.js | 22 LTS 推荐 | 运行 Next.js 前端 |
| npm | 跟随 Node.js 安装 | 安装前端依赖 |
| Python | 3.11 或以上 | 运行 Python AI 服务 |

## 2. 检查环境是否安装成功

在 PowerShell 中执行：

```powershell
git --version
docker --version
docker compose version
wsl --status
java -version
mvn -version
node -v
npm -v
python --version
```

重点确认：

- `java -version` 能看到 Java 21。
- `docker compose version` 能正常输出版本。
- `python --version` 是 3.11 或更高。
- Docker Desktop 能正常启动，没有 virtualization 相关报错。

## 3. 下载项目代码

```powershell
git clone <你的 GitHub 仓库地址> paperX
cd paperX
```

如果 Git 提示：

```text
fatal: detected dubious ownership in repository
```

可以执行：

```powershell
git config --global --add safe.directory E:/paperX
```

如果项目不在 `E:/paperX`，就把路径改成你自己的项目路径。

## 4. 初始化环境变量文件

项目的环境变量模板在：

```text
main/.env.example
```

第一次下载项目后，复制一份：

```powershell
cd main
Copy-Item .env.example .env
```

当前本地开发端口如下：

| 服务 | 本机端口 |
|---|---:|
| 后端服务 | 8080 |
| AI 服务 | 8000 |
| MySQL | 3307 |
| RabbitMQ | 5672 |
| RabbitMQ 管理页面 | 15672 |
| MinIO API | 9000 |
| MinIO 管理页面 | 9001 |
| Milvus | 19530 |

注意：本项目 MySQL 使用的是本机 `3307` 端口，因为很多电脑本地已经有 MySQL 占用了 `3306`。

## 5. 启动本地基础设施

基础设施包括：

- MySQL
- RabbitMQ
- MinIO
- Milvus

启动命令：

```powershell
cd E:\paperX\main
docker compose up -d
```

查看容器是否启动成功：

```powershell
docker ps
```

正常应该能看到：

```text
paperx-mysql
paperx-rabbitmq
paperx-minio
paperx-milvus
```

常用管理页面：

- RabbitMQ 管理页面：`http://localhost:15672`
- MinIO 管理页面：`http://localhost:9001`

账号密码看：

```text
main/.env.example
```

## 6. 后端环境配置

后端目录：

```text
main/backend
```

安装依赖并运行测试：

```powershell
cd E:\paperX\main\backend
mvn test
```

启动后端：

```powershell
mvn spring-boot:run
```

后端地址：

```text
http://localhost:8080
```

## 7. AI 服务环境配置

AI 服务目录：

```text
main/ai-service
```

创建 Python 虚拟环境：

```powershell
cd E:\paperX\main\ai-service
python -m venv .venv
```

激活虚拟环境：

```powershell
.\.venv\Scripts\Activate.ps1
```

如果 PowerShell 不允许激活虚拟环境，先执行一次：

```powershell
Set-ExecutionPolicy -Scope CurrentUser RemoteSigned
```

安装依赖：

```powershell
python -m pip install --upgrade pip
python -m pip install -e .
```

运行 AI 服务测试：

```powershell
python -m pytest
```

启动 RabbitMQ 论文解析 worker：

```powershell
python -m app.core.rabbitmq_worker
```

## 8. 前端环境配置

前端目录：

```text
main/frontend
```

安装依赖：

```powershell
cd E:\paperX\main\frontend
npm install
```

运行测试：

```powershell
npm run test
```

启动前端开发服务：

```powershell
npm run dev
```

前端地址：

```text
http://localhost:3000
```

## 9. 日常开发启动顺序

建议每次开发按这个顺序启动。

第一步，启动基础设施：

```powershell
cd E:\paperX\main
docker compose up -d
```

第二步，启动后端：

```powershell
cd E:\paperX\main\backend
mvn spring-boot:run
```

第三步，启动 AI worker：

```powershell
cd E:\paperX\main\ai-service
.\.venv\Scripts\Activate.ps1
python -m app.core.rabbitmq_worker
```

第四步，启动前端：

```powershell
cd E:\paperX\main\frontend
npm run dev
```

## 10. 后端基础接口测试

登录：

```powershell
$login = Invoke-RestMethod `
  -Method Post `
  -Uri http://localhost:8080/api/v1/auth/login `
  -ContentType "application/json" `
  -Body '{"username":"demo","password":"password123"}'

$headers = @{ Authorization = "Bearer $($login.accessToken)" }
```

查看知识库列表：

```powershell
Invoke-RestMethod `
  -Method Get `
  -Uri http://localhost:8080/api/v1/knowledge-bases `
  -Headers $headers
```

查看某个知识库下的论文列表：

```powershell
Invoke-RestMethod `
  -Method Get `
  -Uri http://localhost:8080/api/v1/knowledge-bases/3001/papers `
  -Headers $headers
```

## 11. 提交代码前检查

先看当前改了哪些文件：

```powershell
git status --short
```

确认没有不该提交的文件后，再运行相关测试。

后端测试：

```powershell
cd E:\paperX\main\backend
mvn test
```

AI 服务测试：

```powershell
cd E:\paperX\main\ai-service
python -m pytest
```

前端测试：

```powershell
cd E:\paperX\main\frontend
npm run test
```

暂存并提交：

```powershell
git add .
git commit -m "你的提交说明"
```

推送到 GitHub：

```powershell
git push
```

说明：

- `commit` 只是提交到本机 Git 仓库。
- `push` 才会同步到 GitHub。
- 不一定每次 `commit` 后都要马上 `push`，但如果不 `push`，GitHub 上看不到最新代码。

## 12. 常见问题

### Docker Desktop 报 Virtualization support not detected

检查下面几项：

- BIOS 中是否开启了虚拟化。
- Windows 是否安装了 WSL 2。
- 安装 WSL 2 和 Docker Desktop 后是否重启过电脑。
- 执行 `wsl --status` 看 WSL 是否可用。

### 3306 端口被占用

本项目 MySQL 映射到本机 `3307` 端口。

如果你修改端口，需要同步检查：

```text
main/.env
main/backend/src/main/resources/application-local.yml
main/docker-compose.yml
```

### PowerShell 无法激活 Python 虚拟环境

执行：

```powershell
Set-ExecutionPolicy -Scope CurrentUser RemoteSigned
```

然后重新激活：

```powershell
.\.venv\Scripts\Activate.ps1
```

### Maven 下载依赖失败

可能原因：

- 网络不通。
- 代理或 VPN 配置有问题。
- Maven 中央仓库访问失败。

网络恢复后重新执行：

```powershell
mvn test
```

### npm audit 提示漏洞

不要直接无脑执行：

```powershell
npm audit fix --force
```

原因是 `--force` 可能会强制升级大版本依赖，导致项目构建或测试出问题。

更稳妥的方式是先确认：

- 漏洞是否影响生产环境。
- 漏洞是否只存在于本地开发工具。
- 是否可以通过普通升级解决，而不是强制升级大版本。

## 13. 新电脑最短启动流程

如果你已经安装好了所有软件，最短流程是：

```powershell
git clone <你的 GitHub 仓库地址> paperX
cd paperX\main
Copy-Item .env.example .env
docker compose up -d
```

然后分别启动：

```powershell
cd E:\paperX\main\backend
mvn spring-boot:run
```

```powershell
cd E:\paperX\main\ai-service
python -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install -e .
python -m app.core.rabbitmq_worker
```

```powershell
cd E:\paperX\main\frontend
npm install
npm run dev
```
