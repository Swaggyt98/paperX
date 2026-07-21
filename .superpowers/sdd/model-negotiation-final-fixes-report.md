# OpenAI-compatible 模型能力协商最终修复报告

日期：2026-07-21
状态：实现完成，自动化回归通过；真实个人知识库端到端兼容验收仍待完成

## 修复范围

本轮只修改 `OpenAICompatibleLLMProvider`、Provider 单元测试和项目进度记录：

1. `ChatOpenAI` 构造时显式传入 `max_retries=0`，并验证 LangChain Chat Model 与 OpenAI 根客户端均为零重试。
2. 使用标准库 `threading.Lock` 和双重检查实现冷协商单飞；普通缓存命中不获取协商锁。
3. 缓存模式兼容性失效时，由一个调用者清除并重新协商；等待者复用新缓存，保留原有固定顺序和 `prompt_json` 失效恢复行为。
4. fenced JSON 只在末行完整且仅包含三个反引号时剥离围栏，拒绝把尾随解释文本误当作闭合 fence。

未增加 Provider 特定分支、依赖、配置变量、数据库、Backend 或 Frontend 改动，也未输出或记录 API Key。

## 根因

- `langchain-openai` 在未显式配置时让 OpenAI 根客户端使用默认重试次数，绕过了 Provider 的“不对鉴权、限流、超时、网络和 5xx 做重复模型调用”边界。
- `_structured_output_method` 原为无同步的共享缓存。多个冷调用可同时观察到空缓存并分别执行完整能力协商。
- fenced JSON 解析仅检查整个字符串 `endswith("```")`。因此末行形如 `trailing explanation ``` ` 的内容会被整行删除，前面的 JSON 被错误接受。

## TDD 记录

### RED

命令：

```powershell
cd E:\paperX\main\ai-service
& 'D:\anaconda3\envs\paperx-ai\python.exe' -m pytest tests/test_llm_provider.py -q
```

结果：`3 failed, 35 passed`。

- `test_provider_disables_chat_openai_client_retries`：实际 `ChatOpenAI.max_retries` 为 `None`，未证明根客户端零重试。
- `test_provider_negotiates_once_for_concurrent_cold_callers`：第二个冷调用未等待单飞锁。
- `test_provider_rejects_fenced_json_with_trailing_explanation`：尾随说明未触发 `InvalidAgentOutput`。

构造级测试没有发起网络请求。测试仅通过 pytest `monkeypatch` 在当前测试进程内临时移除机器的 `ALL_PROXY`/`all_proxy`，退出测试后自动恢复；没有安装 SOCKS 依赖，也没有修改系统或项目环境配置。

### GREEN

Provider 专项：

```powershell
& 'D:\anaconda3\envs\paperx-ai\python.exe' -m pytest tests/test_llm_provider.py -q
```

结果：`38 passed in 4.36s`。

Provider、Agent Graph 与 Agent API 专项：

```powershell
& 'D:\anaconda3\envs\paperx-ai\python.exe' -m pytest tests/test_llm_provider.py tests/test_agent_graph.py tests/test_agent_api.py -q
```

结果：`57 passed, 1 warning in 5.25s`。警告是现有 FastAPI TestClient 的 Starlette/httpx 弃用提示。

完整 AI 回归：

```powershell
& 'D:\anaconda3\envs\paperx-ai\python.exe' -m pytest -q
```

结果：`253 passed, 1 skipped, 2 warnings in 6.58s`。除上述 TestClient 警告外，另一个是现有 pymilvus 对 `pkg_resources` 的弃用提示。

`git diff --check` 通过。

## 并发行为验证

- 冷缓存测试用 `Event` 和可观察锁确定性地阻塞首个 `json_schema` 调用，并证明第二个调用等待同一协商。最终调用序列为 `json_schema -> function_calling -> function_calling`：能力协商只发生一次，等待者直接使用选中的 `function_calling` 缓存。
- 暖缓存测试用双线程 `Barrier` 要求两个 `json_schema` 缓存命中同时进入 fake model。若暖调用被全局锁串行化，Barrier 会失败；当前测试通过。
- 原有“缓存结构化模式失效后重新协商”和“缓存 prompt JSON 失效后重新协商”测试继续通过。暖调用成功后不回写缓存，避免并发失效期间用旧模式覆盖新选择。

## 本轮明确不实施的评审项

1. 固定本地开发令牌和默认 `local` profile：这是此前针对 loopback 本地开发的明确决定；生产令牌硬化已延期。本轮 Provider 协商修复不改变该决策，也不扩展认证配置。
2. merged-chunk 段落引用选择：属于检索元数据、引用映射和 Backend 持久化语义，不属于模型能力协商。跨模块修改会突破当前功能边界。
3. 50 问 Eval 门禁完整性：这是 QA/Agent MVP 的外部质量验收门禁；仓库仍没有经评审的 50 问专家集。本轮不虚构数据集或验收结果，功能状态保持“真实兼容验收待完成”。
4. assistant `reply_to_message_id` 与同会话并发请求：需要 Backend 数据模型、API 契约和会话并发策略设计，超出 Provider 进程内协商缓存的职责。本轮不增加数据库、Backend 或 Frontend 改动。

## 自审

- 零重试在真实 `ChatOpenAI` 与 OpenAI 根客户端构造对象上验证，不依赖 fake，也不触发网络。
- 单飞锁只覆盖缓存为空或兼容性失效后的协商；普通缓存调用走无锁快路径。
- 双重检查在锁内重新读取缓存，等待调用者不会重复冷协商。
- 缓存失效后不会立即重试刚失败的模式，原有固定降级顺序和异常边界保持不变。
- Prompt JSON 仍使用完整 `json.loads` 和 Pydantic 校验，不扫描、截取或修复自然语言中的 JSON。
- 未新增依赖、配置、Provider/模型/域名分支、服务或公共 API；没有读取、打印或提交真实密钥。

## 遗留关注

- 真实 Provider 冒烟已有历史记录，但个人知识库端到端问答链路尚未运行，因此不能标记为“已完成”。
- 两条第三方弃用警告不影响本轮结果，且修复它们需要依赖升级，超出本轮范围。

## 追加：并发测试稳定性修复

2026-07-21 将冷协商并发测试中等待第二线程尝试协商锁的超时从 `0.5s` 调整为 `5s`，与同一测试内其他并发等待保持一致，避免慢调度环境产生假阴性。未修改生产代码。

验证命令：

```powershell
& 'D:\anaconda3\envs\paperx-ai\python.exe' -m pytest tests/test_llm_provider.py -q
```

结果：`38 passed in 5.16s`；`git diff --check` 通过。
