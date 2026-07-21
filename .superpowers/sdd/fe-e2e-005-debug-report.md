# FE-E2E-005 时序不稳定调试报告

日期：2026-07-21

## 范围

仅诊断并修复 `main/frontend/src/tests/e2e/qa.spec.ts` 中 FE-E2E-005 的测试同步竞态。未修改生产代码、依赖、配置、`AGENTS.md`、`SETUP.md` 或 Task 8 报告。

## 根因

点击“发送问题”后，`QaWorkspace.handleSend` 会先同步设置 React 的 `sending` 状态，再创建首个会话并发送 messages POST。测试原先等待“正在分析证据…”按钮禁用，然后立即读取由 Playwright route handler 赋值的共享变量 `requestBody`。

按钮禁用只证明 React busy state 已经渲染，不保证 Playwright 的 messages route handler 已执行。两条事件链独立调度，因此断言偶发先于 route 赋值，得到 `undefined`。断言失败还会跳过原来的 `resolveRequest()`，使被测试请求永久 pending，并进一步造成测试进程或自启 Next dev server 清理超时。

原样代码重复运行 10 次得到 9 次通过、1 次失败；失败内容为预期 `{ question: "比较这些方法", answerMode: "table_compare" }`，实际 `undefined`。其余通过样本和 route 追踪均表明生产代码确实发送了 POST。

## RED

在不改生产代码的前提下，临时用条件 gate 阻止 route handler 写入共享变量，再等待按钮禁用并读取该变量。单次运行稳定失败，证明“按钮禁用”不是“请求已被 route 捕获”的同步条件。诊断 gate 随后删除，未保留在最终代码中。

## 最小修复

- 将 `requestBody` 共享变量改为由 messages route handler resolve 的 Promise。
- 断言前显式等待该 Promise，直接同步到所需的请求事件。
- 在 `finally` 中释放被刻意挂起的响应，确保即使后续断言失败也不会遗留 pending route。
- 未使用固定 sleep、轮询重试或生产代码改动。

## GREEN 与回归

为隔离 Windows 下 Playwright 自启 webServer 的 teardown，验证期间用独立长驻命令预启动服务：

```powershell
cd main/frontend
npx next dev --hostname 127.0.0.1 --port 3100
```

服务返回 HTTP 200 后运行：

```powershell
npx playwright test src/tests/e2e/qa.spec.ts --grep "FE-E2E-005" --repeat-each=10 --workers=1
# 10 passed，exit 0

npx playwright test src/tests/e2e/qa.spec.ts --workers=1
# 4 passed，exit 0

npx playwright test --workers=1
# 17 passed，exit 0

npx vitest run
# 4 files / 32 tests passed，exit 0
```

停止 dev server 后运行：

```powershell
npm run build
# Next.js production build completed，exit 0
```

首次在 dev server 仍占用 `.next/trace` 时运行构建得到 Windows `EPERM`；停止该验证服务后同一构建命令通过，确认是文件占用而非代码或类型错误。
