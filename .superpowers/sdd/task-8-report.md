# Task 8 Report: 配置、全量回归、真实链路与进度

日期：2026-07-21
基线 commit：`1d300e0`

## 状态

`DONE_WITH_CONCERNS`：配置文档与 AI、Backend、Frontend Vitest、Playwright 和生产构建自动化回归已稳定通过；`FE-E2E-005` 的时序缺陷已在 `c2b9ccd` 修复并完成最终复审。真实个人知识库 QA 链路因本机未配置 `LLM_API_KEY` / `LLM_MODEL` 且应用服务未启动而未执行；仓库中未找到经评审的 50 问专家集，质量门禁未执行。因此 QA/Agent MVP 仍不能标记为“已完成”。

## 配置与文档

- `main/.env.example` 已补齐 `AI_SERVICE_BASE_URL`、`AI_SERVICE_TIMEOUT`、`LLM_BASE_URL`、`LLM_API_KEY`、`LLM_MODEL`、`LLM_TIMEOUT_SECONDS` 和 `QA_RETRIEVAL_TOP_K=8`。
- `SETUP.md` 已明确：`LLM_API_KEY` 和 `LLM_MODEL` 仅在调用 Agent endpoint 时必需；`/health`、parser、embedding 和对应自动化测试不需要真实 LLM 凭据。
- 新增了独立 Agent 依赖验证命令、AI HTTP 进程的 Agent 变量启动示例、仅本地 QA 双用户准备、8 步个人知识库 QA 人工验收清单，以及 Frontend 全量测试、构建和 E2E 命令。
- 未修改模块 README，未提交任何真实密钥。
- 用户已确认在 Node.js 22.11 兼容条件下保留 `jsdom@^26.1.0`；本任务未调整该依赖。

### Task 8 文档审查修复

- 核对 `V2__auth_schema.sql`、`SecurityConfig` 和当前 API 后，确认项目无注册 API，且当前所有用户 API 只要求 `authenticated`。`SETUP.md` 因此新增了仅本地的 `paperx_qa_owner` / `paperx_qa_other` 幂等创建步骤，两者不写入 `user_roles`，并明确 owner 创建验收数据、other 仅执行第 8 步所有权隔离检查。
- 用 Spring Security Crypto 6.4.2 的 `BCryptPasswordEncoder.matches("paperx-local-qa", hash)` 在 JShell 中验证文档中的 BCrypt hash，结果为 `true`。PowerShell 示例使用单引号 here-string 保留 hash 中的 `$`；并使用只读 `SELECT 1`、已迁移的 `paperx_test` schema 上的归属数据检查，以及 `START TRANSACTION ... ROLLBACK` 验证 here-string 管道、幂等创建与空账号清理 SQL 语法，未保留数据库变更。本机 `paperx` schema 尚未有 V10 `qa_sessions`，因此文档额外明确清理检查前必须先启动 Backend 完成 V1-V11 迁移。
- 核对全仓后确认当前没有论文/知识库 `DELETE` API，数据表也不支持跨 MySQL、MinIO 和 Milvus 的产品级自动级联清理。修复后的文档不再声称可通过产品删除验收数据：已有归属数据时禁止单独删用户；推荐在专用临时本地环境验收，并由用户明确选择 `docker compose down -v` 删除全部本地数据。仅在账号没有任何知识库、论文或 QA 会话时，才提供 `login_sessions -> user_roles -> users` 的空账号清理顺序。

## 自动化回归证据

### Agent 依赖

命令：

```powershell
conda run -n paperx-ai python -c "import langgraph, langchain_core, langchain_openai; print('Agent dependencies OK')"
```

结果：exit 0，输出 `Agent dependencies OK`。

### AI Service

命令：

```powershell
cd E:\paperX\main\ai-service
conda run -n paperx-ai python -m pytest -q
```

结果：exit 0，`132 passed, 1 skipped, 2 warnings in 1.45s`。两条 warning 分别是 Starlette TestClient 的 `httpx` 弃用提示和 pymilvus 对 `pkg_resources` 的弃用提示，无测试失败。

### Backend

命令：

```powershell
cd E:\paperX\main\backend
mvn test
```

结果：exit 0，`Tests run: 83, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`。Flyway 提示当前版本尚未声明验证 MySQL 8.4，Mockito 提示未来 JDK 将限制动态 agent，均未导致失败。

### Frontend Vitest

按计划先执行：

```powershell
cd E:\paperX\main\frontend
npm run test -- --run
```

该次执行意外进入 watch 模式。Vitest 已报告 `4 passed` 测试文件和 `32 passed` 测试，但进程等待文件变化，最终被执行器超时终止。该次日志只能证明进入了 watch，不对 npm 或 PowerShell 的参数传递原因作进一步归因。

为取得可靠的非 watch 退出码，执行等价命令：

```powershell
npx vitest run
```

结果：exit 0，`4 passed` 测试文件，`32 passed` 测试。

`SETUP.md` 已将 `npx vitest run` 记录为当前环境已验证、可靠退出的标准命令。

### Frontend Build

命令：

```powershell
npm run build
```

结果：exit 0，Next.js 15.5.20 编译、类型检查、静态页生成和 build trace 均完成。

### Frontend Playwright

首次按计划直接执行：

```powershell
npm run test:e2e
```

结果：命令在 240 秒时被执行器超时终止，超时前显示 17 项中 16 项 `ok`、`FE-E2E-005` 一项 `x`，且 Next.js dev server teardown 未正常结束。单独使用预启动的本地 dev server 复现该项时，曾观察到 `requestBody` 在断言时仍为 `undefined`，表明该测试存在时序波动。本任务按范围约束未修改业务或 E2E 测试代码。

保持本地 3100 端口 dev server 预启动后，再次执行同一条全量命令，避免 Playwright 负责 server teardown：

```powershell
npm run test:e2e
```

该次全量结果：exit 0，`17 passed (18.6s)`。由于先前已观察到 `FE-E2E-005` 失败，又执行五次稳定性复验：

```powershell
npx playwright test src/tests/e2e/qa.spec.ts --grep "FE-E2E-005" --workers=1 --repeat-each=5 --reporter=line
```

结果：exit 1，`2 passed, 3 failed (10.9s)`。三次失败均是第 93 行在 route handler 赋值前读取 `requestBody`，期望 `{ question: "比较这些方法", answerMode: "table_compare" }`，实际为 `undefined`。这证明该 E2E 测试存在可复现的时序不稳定，不能因为某次全量 17/17 而标记 E2E 稳定验收完成。本任务按范围约束未修改业务或测试代码。预启动的测试服务器在验证后已停止。

## 后续自动回归缺陷修复

`c2b9ccd` 根据 `.superpowers/sdd/fe-e2e-005-debug-report.md` 修复了 `FE-E2E-005` 本身的测试同步竞态，未修改生产代码。根因是测试原先仅等待 React `sending` 状态导致的按钮禁用，但该状态不能证明 Playwright messages route handler 已将请求体写入共享变量。修复改为等待由 route handler resolve 的 Promise，并在 `finally` 中释放被挂起的响应，避免断言失败后遗留 pending route。

修复后在预启动的 3100 端口 dev server 上完成最终验证：

- `FE-E2E-005 --repeat-each=10 --workers=1`：`10/10` 通过。
- QA E2E 文件：`4/4` 通过。
- Playwright 全量：`17/17` 通过。
- Frontend Vitest：`32/32` 通过。
- Next.js 生产构建：停止占用 `.next/trace` 的 dev server 后通过。

该修复已完成基于调试报告、变更 diff 和验证记录的只读最终复审，结论为 `Approved`。本报告保留上方修复前的失败证据，用于说明缺陷的可复现性和修复必要性；当前自动化验收状态以本节的修复后证据为准。

## 真实个人知识库 QA 验收

未执行 8 步验收，不伪造结果。已做的只读环境盘点如下：

- Docker Engine 29.6.1 可用；MySQL、RabbitMQ、MinIO 和 Milvus 四个容器均处于 `Up` 状态。
- Frontend 3000、Backend 8080 和 AI HTTP 8000 端口未监听；本机当前未配置 `LLM_API_KEY`、`LLM_MODEL`、`LLM_BASE_URL` 或 `OPENAI_API_KEY`。
- 对本地生产数据库的只读盘点显示约 4 个知识库、9 篇论文和 337 个段落；当前 `paperx` schema 尚未通过本地 Backend 启动应用 V10/V11 QA 迁移，因此尚无 QA 会话验收数据。
- 由于缺少真实 LLM 凭据和模型名，启动剩余服务也无法完成 Agent 回答；本任务未清理、修改或伪造用户数据。

恢复验收需要：由用户在 AI HTTP 进程中配置可用的 OpenAI-compatible `LLM_API_KEY` 与 `LLM_MODEL`，启动 Backend、AI HTTP、两个 Worker 和 Frontend，然后按 `SETUP.md` 的 8 步清单执行。

## 50 问专家质量门禁

未执行。仓库扫描只找到 `main/ai-service/fixtures/qa_eval_cases.json` 中的 7 类确定性 smoke cases，未找到经评审的 50 问专家数据集或人工复核记录。未记录模型、Embedding 模型、Prompt 版本和质量阈值结果，不得将 7 问 smoke runner 结果冒充为 50 问验收。

## 自查

- Task 8 配置与文档提交仅修改 `main/.env.example`、`SETUP.md`、`AGENTS.md` 和本报告；后续 `c2b9ccd` 仅修改 `FE-E2E-005` 测试同步方式和增加调试报告，没有修改生产代码或依赖版本。
- `git diff --check` 通过。
- 最终进度保持“实现完成，自动化回归通过，真实链路/质量验收待完成”，不标记为“已完成”。
