<#
.SYNOPSIS
    PaperX 本地服务一键启动脚本
.DESCRIPTION
    依次启动：后端 → AI HTTP → PDF 解析 Worker → Embedding Worker → 前端
    每个长运行服务在独立 PowerShell 窗口中启动。
.NOTES
    使用方式：在项目根目录执行 .\main\start-all.ps1  或  cd main; .\start-all.ps1
    首次使用前请按 SETUP.md 完成环境配置（conda env、pip install、npm install）
    基础设施 (Docker) 请手动启动后再执行本脚本
#>

$ErrorActionPreference = "Stop"
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$mainDir = $scriptDir

Write-Host "========================================" -ForegroundColor Cyan
Write-Host "  PaperX 服务启动" -ForegroundColor Cyan
Write-Host "========================================" -ForegroundColor Cyan
Write-Host ""

# ── 1. 后端 (Spring Boot) ────────────────────────
Write-Host "[1/5] 启动后端 (Spring Boot, :8080)..." -ForegroundColor Yellow
$backendDir = "$mainDir\backend"
$env:AI_SERVICE_BASE_URL = "http://localhost:8000"
$env:AI_SERVICE_TIMEOUT = "190s"
Start-Process powershell -ArgumentList @(
    "-NoExit",
    "-Command",
    "Write-Host '=== PaperX Backend (Spring Boot) ===' -ForegroundColor Cyan; " +
    "Write-Host '端口: 8080 | Ctrl+C 停止' -ForegroundColor Gray; " +
    "cd '$backendDir'; " +
    "mvn spring-boot:run"
)
Write-Host "[1/5] 后端窗口已打开" -ForegroundColor Green
Write-Host ""

# ── 2. AI HTTP 服务 ──────────────────────────────
Write-Host "[2/5] 启动 AI HTTP 服务 (FastAPI, :8000)..." -ForegroundColor Yellow
$aiServiceDir = "$mainDir\ai-service"
Start-Process powershell -ArgumentList @(
    "-NoExit",
    "-Command",
    "Write-Host '=== PaperX AI HTTP 服务 (FastAPI) ===' -ForegroundColor Cyan; " +
    "Write-Host '端口: 8000 | Ctrl+C 停止' -ForegroundColor Gray; " +
    "conda activate paperx-ai; " +
    "cd '$aiServiceDir'; " +
    "python -m uvicorn app.main:app --host 127.0.0.1 --port 8000"
)
Write-Host "[2/5] AI HTTP 服务窗口已打开" -ForegroundColor Green
Write-Host ""

# ── 3. PDF 解析 Worker ───────────────────────────
Write-Host "[3/5] 启动 PDF 解析 Worker..." -ForegroundColor Yellow
Start-Process powershell -ArgumentList @(
    "-NoExit",
    "-Command",
    "Write-Host '=== PaperX PDF 解析 Worker ===' -ForegroundColor Cyan; " +
    "Write-Host '消费 RabbitMQ 解析任务 | Ctrl+C 停止' -ForegroundColor Gray; " +
    "conda activate paperx-ai; " +
    "cd '$aiServiceDir'; " +
    "python -m app.core.rabbitmq_worker"
)
Write-Host "[3/5] PDF 解析 Worker 窗口已打开" -ForegroundColor Green
Write-Host ""

# ── 4. Embedding Worker ──────────────────────────
Write-Host "[4/5] 启动 Embedding Worker..." -ForegroundColor Yellow
Start-Process powershell -ArgumentList @(
    "-NoExit",
    "-Command",
    "Write-Host '=== PaperX Embedding Worker ===' -ForegroundColor Cyan; " +
    "Write-Host '消费 RabbitMQ Embedding 任务 | Ctrl+C 停止' -ForegroundColor Gray; " +
    "conda activate paperx-ai; " +
    "cd '$aiServiceDir'; " +
    "python -m app.core.embedding_worker"
)
Write-Host "[4/5] Embedding Worker 窗口已打开" -ForegroundColor Green
Write-Host ""

# ── 5. 前端 ───────────────────────────────────────
Write-Host "[5/5] 启动前端 (Next.js, :3000)..." -ForegroundColor Yellow
$frontendDir = "$mainDir\frontend"
Start-Process powershell -ArgumentList @(
    "-NoExit",
    "-Command",
    "Write-Host '=== PaperX Frontend (Next.js) ===' -ForegroundColor Cyan; " +
    "Write-Host '端口: 3000 | Ctrl+C 停止' -ForegroundColor Gray; " +
    "cd '$frontendDir'; " +
    "npm run dev"
)
Write-Host "[5/5] 前端窗口已打开" -ForegroundColor Green
Write-Host ""

# ── 完成 ──────────────────────────────────────────
Write-Host "========================================" -ForegroundColor Cyan
Write-Host "  服务启动完成！" -ForegroundColor Cyan
Write-Host "========================================" -ForegroundColor Cyan
Write-Host ""
Write-Host "  前端        http://localhost:3000" -ForegroundColor Gray
Write-Host "  后端        http://localhost:8080" -ForegroundColor Gray
Write-Host "  AI 健康检查 http://localhost:8000/health" -ForegroundColor Gray
Write-Host ""
Write-Host "各服务运行在独立 PowerShell 窗口中，按 Ctrl+C 停止。" -ForegroundColor Yellow
