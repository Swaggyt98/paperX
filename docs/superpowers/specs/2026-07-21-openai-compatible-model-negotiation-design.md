# PaperX OpenAI-compatible 模型能力协商设计

日期：2026-07-21

状态：实现完成，真实 DeepSeek 兼容调用通过；完整 QA 链路稳定性验收未通过

## 背景

PaperX QA/Agent MVP 已通过 `LLMProvider` 隔离 LangGraph 与具体模型调用，但当前真实实现直接调用 LangChain `with_structured_output`。现有 `langchain-openai` 默认使用 OpenAI 原生 `json_schema` Structured Outputs，因此仅实现基础 Chat Completions、Function Calling 或 `json_object` JSON Output 的 OpenAI-compatible 服务可能返回 `QA_MODEL_FAILED`。这与 TDD 中“默认兼容 OpenAI-style API，具体模型可替换”的目标不一致。

本设计先解决部署管理员切换模型的基础能力。管理员继续通过现有地址、API Key、模型名和超时配置选择模型；用户级模型设置页面、API Key 录入与持久化方式后续单独设计。

## 目标

- 支持任意实现 OpenAI-compatible Chat Completions 的服务，包括只支持普通文本输出的兼容接口。
- 不依据域名、厂商名或模型名编写特殊分支。
- 保留 Pydantic Schema、引用身份和 LangGraph 后置校验，不因扩大兼容范围降低回答约束。
- 以最小改动扩展现有 `OpenAICompatibleLLMProvider`，不新增服务、数据库表或顶层模块。
- 对成功的结构化输出方式做进程内缓存，避免每次问答重复协商。

## 非目标

- 用户级模型配置页面、密钥加密存储或模型配置数据库。
- Anthropic、Gemini 等非 OpenAI Chat Completions 协议的专用适配器。
- 自动拉取供应商模型列表、价格或上下文窗口。
- 在请求失败时切换到另一模型或平台。
- 保证无法遵守 JSON 指令的低能力模型完成严格科研问答。

## 方案选择

采用通用自动降级，不采用管理员手工选择结构化模式，也不按厂商创建 Provider。

手工选择模式会要求管理员理解供应商协议细节；厂商 Provider 会产生持续增长的特殊分支，且无法满足“任意兼容接口”。自动降级可以保持现有配置契约，并将差异限制在一个 Provider 内。

## 调用流程

`OpenAICompatibleLLMProvider` 对 `judge` 和 `answer` 使用同一套能力协商：

```text
Pydantic Schema + messages
  -> json_schema
  -> function_calling
  -> json_mode
  -> 普通 Chat Completions + Prompt JSON
  -> Pydantic 校验
```

前三种模式继续复用 LangChain `with_structured_output(schema, method=...)`；其中 `json_mode` 还必须在消息中加入当前 Pydantic JSON Schema，因为该协议只保证返回 JSON，不负责传递具体字段约束。普通模式使用现有 Chat Model 的 `invoke`，加入同一份 Schema 和“只返回 JSON”的约束，再用标准库 `json.loads` 与 `schema.model_validate` 校验结果。仅允许剥离包裹完整结果的 Markdown JSON code fence，不从任意自然语言中猜测或截取 JSON。

Provider 保存一个进程内的成功模式。下一次结构化调用先尝试缓存模式；如果该模式对另一 Schema 出现协议不兼容或结构解析失败，则清除缓存并重新按固定顺序协商。缓存不持久化，不进入数据库，不跨进程共享。

## 降级边界

以下情况允许尝试下一种输出模式：

- 服务返回 `400` 或 `422`，表明当前 `response_format`、tool/function 或 Schema 不受支持。
- LangChain 无法解析结构化结果。
- 返回内容可读取，但不能通过目标 Pydantic Schema 校验。

以下情况禁止切换结构化输出模式：

- `401` 或 `403` 鉴权失败。
- `429` 限流或配额不足。
- 网络连接失败、读取超时或连接超时。
- 服务端 `5xx`。

`401/403/429` 必须立即失败且不得重试。为恢复人工验收中已确认的冷启动瞬时错误，连接错误、超时、`408` 和 `5xx` 可以在 1.5 秒后对同一结构化操作重试一次，但不得借此切换模型、无限重试或绕过 Schema 与引用校验。该恢复属于执行重试，不属于能力协商降级。

前三种结构化模式均不可用时，普通 Chat Completions 是兼容兜底，不是另一个模型兜底。普通模式返回非法 JSON 或 Schema 不匹配时，抛出 `InvalidAgentOutput`，由现有 API 映射为 `QA_RESPONSE_INVALID`。鉴权、限流、网络和服务端错误沿现有路径映射为 `QA_MODEL_FAILED`。

## 数据与安全

本阶段不改变配置来源和 API 契约。仍使用：

- `LLM_BASE_URL`
- `LLM_API_KEY`
- `LLM_MODEL`
- `LLM_TIMEOUT_SECONDS`

日志可以记录模型名、选中的输出模式、HTTP 状态码、异常类型和耗时；不得记录 API Key、完整问题、完整回答、论文原文、Schema 填充值或引用原文。

## 与 LangGraph 的关系

LangGraph 状态、节点、条件边和 Backend 契约保持不变。`AgentNodes` 继续只依赖 `LLMProvider`，能力协商完全封装在真实 Provider 内。`judge`、`answer` 的 Pydantic 返回类型不变，因此检索、证据等级、拒答、引用映射和后置校验无需感知具体输出模式。

## 测试设计

按 TDD 先扩展 `tests/test_llm_provider.py`，使用 fake Chat Model，不访问真实网络：

1. `json_schema` 成功后被缓存，后续调用不再尝试其他模式。
2. `json_schema` 返回协议不支持后，自动使用 `function_calling`。
3. 前三种模式均不支持时，普通 JSON Prompt 结果通过 Pydantic 校验。
4. 缓存模式在另一 Schema 上失效后清除缓存并重新协商。
5. `401/403`、`429` 不触发额外模型调用；连接错误、超时、`408` 和 `5xx` 最多重试一次。
6. 普通模式返回 Markdown JSON code fence 时可以解析完整 JSON。
7. 普通模式返回自然语言、截断 JSON 或 Schema 不匹配时抛出 `InvalidAgentOutput`。
8. 现有 Agent graph、API、Eval 和完整 AI 测试保持通过。

自动化回归通过后，使用真实 OpenAI-compatible 服务完成一次个人知识库问答验收，至少验证：

- DeepSeek 或另一个不支持 OpenAI 原生 `json_schema` 的服务能够完成回答。
- 回答包含真实检索命中的引用。
- 第二次问答复用已协商模式。
- 错误日志不包含 API Key 或论文内容。

真实链路未通过前，只能标记为“实现完成，真实兼容验收待完成”，不能标记功能已完成。

## 预期改动范围

实现阶段优先限制在以下现有文件：

- `main/ai-service/app/agent/provider.py`
- `main/ai-service/tests/test_llm_provider.py`
- `SETUP.md`
- `AGENTS.md`

只有测试证明现有异常边界无法表达安全降级时，才允许对相邻 Agent API 错误映射做最小调整。不得为本功能新增厂商目录、Provider 注册中心、数据库迁移或前端页面。
