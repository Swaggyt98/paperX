# 科研助手 AI Agent TDD 测试驱动文档 v1.0

版本：v1.0  
日期：2026-07-13  
读者：研发团队  
依据：`docs/PRD/科研助手 AI Agent 产品需求文档 PRD v0.1.pdf`

## 1. 文档目标

本文档用于指导科研助手 AI Agent 的测试驱动开发。文档不作为项目计划，也不描述开发排期，而是把 PRD 中的 MVP 功能拆解为可执行、可验证、可回归的测试设计。

本项目的 TDD 原则：

1. 先写失败测试，再写实现代码。
2. 每个模块必须有明确职责、输入输出、依赖边界和完成标准。
3. 每个核心能力必须能被自动化测试或 AI Eval 评测证明。
4. AI 回答不能只靠人工主观判断，必须通过结构化输出、引用命中、拒答正确性、证据充分度和人工复核共同验证。
5. 删除、权限、引用、高亮、证据不足拒答等高风险功能必须有回归测试。

## 2. 已确认技术方案

| 层级 | 技术选择 | 说明 |
|---|---|---|
| 前端 | Next.js + React + TypeScript | 前后端分离，负责用户端和后台管理页面 |
| 基础业务后端 | Java Spring Boot 模块化单体 | 负责用户、权限、知识库、论文、问答记录、后台、数据删除编排 |
| AI 服务 | Python FastAPI | 负责 PDF 解析、Embedding、RAG、Agent 编排、AI Eval |
| AI 编排 | LangChain + LangGraph | 用于 RAG 流程、Agent 状态机、工具调用和评测链路 |
| 大模型 | LLMProvider 抽象 | 默认兼容 OpenAI-style API，具体模型可替换 |
| Embedding | EmbeddingProvider 抽象 | 支持 bge、通义、OpenAI-compatible、本地模型等替换 |
| 业务数据库 | MySQL | 存储业务数据、权限、解析状态、引用元数据 |
| 向量数据库 | Milvus | 存储论文段落 chunk 向量和检索元数据 |
| 消息队列 | RabbitMQ | 处理 PDF 解析、向量入库、图谱构建等异步任务 |
| 对象存储 | MinIO | 本地部署测试，存储 PDF 原文件和解析产物 |
| PDF 解析 | 主路径 = Docling，PyMuPDF/pdfplumber 补充 | 通过 ParserProvider 抽象统一输出 |
| Java 测试 | JUnit 5 + Spring Boot Test + Testcontainers + Mockito | 覆盖单元、API、集成测试 |
| Python 测试 | pytest + FastAPI TestClient | 覆盖解析、RAG、Agent、Eval 服务 |
| 前端测试 | Vitest + React Testing Library + Playwright | 覆盖组件、页面和端到端主链路 |

## 3. 系统边界与模块职责

### 3.1 Java Spring Boot 模块化单体

| 模块 | 职责 | 不负责 | 主要依赖 |
|---|---|---|---|
| auth | 登录、JWT 签发、鉴权、权限注解 | AI 服务鉴权内部实现 | MySQL, Spring Security |
| user | 用户、角色、付费状态、白名单 | 支付系统 | MySQL |
| knowledge-base | 知识库创建、编辑、删除、容量限制 | PDF 内容解析 | MySQL |
| paper | PDF 上传记录、论文元数据、论文列表、解析状态 | 文本抽取和向量生成 | MySQL, MinIO, RabbitMQ |
| qa | 问答会话、问题记录、回答结构、历史问答 | 模型推理本身 | MySQL, Python AI 服务 |
| citation | 引用元数据、引用展开、PDF 定位参数 | 前端 PDF 渲染 | MySQL |
| graph | 图谱节点边查询、图谱数据管理 | 图谱算法细节 | MySQL, Python AI 服务 |
| admin | 用户管理、白名单、权限、用量统计、解析失败日志、内置知识库维护 | 普通用户功能页面 | MySQL |
| deletion | 论文和知识库物理删除编排 | 单个存储组件内部实现 | MySQL, MinIO, Milvus, Python AI 服务 |

### 3.2 Python AI 服务

| 模块 | 职责 | 不负责 | 主要依赖 |
|---|---|---|---|
| parser | Docling 解析、fallback 解析、扫描版检测、解析质量评分 | 用户权限判断 | Docling, PyMuPDF, pdfplumber |
| embedding | 文本切块、EmbeddingProvider、向量生成 | 业务容量限制 | Embedding 模型, Milvus |
| retrieval | 当前知识库检索、内置知识库兜底检索、重排序 | 会话保存 | Milvus, MySQL 元数据 |
| agent | LangGraph 问答流程、模式选择、拒答、推断标注 | 用户身份认证 | LLMProvider, retrieval |
| eval | AI Eval 数据集、自动评分、人工复核记录、报告数据 | 线上业务鉴权 | pytest, eval cases |
| graph-builder | 论文关系图、主题聚类图、方法-任务-数据集图生成 | 前端图谱渲染 | MySQL, Milvus, LLMProvider |

## 4. TDD 分层策略

| 测试层级 | 目标 | 典型工具 | 进入条件 |
|---|---|---|---|
| Unit | 验证纯业务规则和状态转换 | JUnit, pytest, Vitest | 每个核心函数或规则先写 |
| API | 验证请求、响应、错误码、权限、参数校验 | SpringBootTest, MockMvc, FastAPI TestClient | 每个接口实现前先写 |
| Integration | 验证 MySQL、RabbitMQ、MinIO、Milvus、AI 服务协作 | Testcontainers, docker compose test env | 涉及外部依赖时必须写 |
| E2E | 验证用户真实流程 | Playwright | 主链路和关键页面交互必须写 |
| Eval | 验证 AI 回答质量 | pytest eval runner, 人工复核表 | RAG/Agent 改动必须跑 |
| Contract | 验证 Java 与 Python、前端与后端契约 | OpenAPI, JSON Schema | 跨服务接口必须写 |

## 5. 测试编号规则

格式：`模块前缀-测试类型-序号`

示例：

- `AUTH-API-001`
- `KB-UNIT-001`
- `PAPER-INT-001`
- `QA-EVAL-001`
- `CITE-E2E-001`
- `GRAPH-API-001`
- `ADMIN-E2E-001`

模块前缀：

| 前缀 | 模块 |
|---|---|
| AUTH | 登录认证与权限 |
| USER | 用户、角色、白名单、付费状态 |
| KB | 知识库 |
| PAPER | 论文上传、列表、详情、解析状态 |
| PARSER | PDF 解析 |
| EMB | Embedding 与向量入库 |
| QA | 问答与 Agent |
| CITE | 引用与 PDF 高亮 |
| GRAPH | 知识图谱 |
| ADMIN | 后台管理 |
| DEL | 物理删除与隐私合规 |
| FE | 前端页面与交互 |
| EVAL | AI 质量评测 |

## 6. 核心数据模型

### 6.1 用户与权限

| 表 | 关键字段 | 说明 |
|---|---|---|
| users | id, username, password_hash, status, created_at | 用户账号 |
| roles | id, code, name | 角色：USER, PAID_USER, ROOT |
| user_roles | user_id, role_id | 用户角色关系 |
| whitelist | id, user_id, enabled, reason, updated_by | 白名单与付费能力控制 |
| login_sessions | id, user_id, token_id, expires_at, revoked | JWT 会话控制，可用于退出登录和封禁 |

### 6.2 知识库与论文

| 表 | 关键字段 | 说明 |
|---|---|---|
| knowledge_bases | id, owner_id, name, research_area, description, tags, visibility, domain, builtin_kb_id | 个人知识库 |
| papers | id, kb_id, owner_id, title, year, venue, authors, keywords, status, file_object_key, file_hash, page_count, size_bytes | 论文主表 |
| paper_parse_tasks | id, paper_id, status, retry_count, error_code, error_message, started_at, finished_at | 异步解析任务 |
| paper_structured_cards | id, paper_id, research_problem, method, experiment_setup, datasets, baselines, results, conclusions, limitations, recommended_questions | 结构化阅读卡片 |
| paper_paragraphs | id, paper_id, page_no, paragraph_index, text, location_json, token_count, chunk_id | 段落级引用和逐行高亮基础；`location_json` 保存页尺寸、旋转角和 `lineRects` |
| paper_tables | id, paper_id, page_no, table_index, html, caption | 表格解析结果 |
| paper_formulas | id, paper_id, page_no, formula_index, latex | 公式解析结果 |

### 6.3 问答、引用与图谱

| 表 | 关键字段 | 说明 |
|---|---|---|
| qa_sessions | id, kb_id, user_id, title, created_at | 问答会话 |
| qa_messages | id, session_id, role, content, answer_mode, evidence_level, status | 问答消息 |
| qa_citations | id, message_id, paper_id, paragraph_id, page_no, quote_text, location_json, support_claim | 引用快照元数据；`location_json` 保存不可变的逐行 PDF 定位 |
| retrieval_records | id, message_id, query, top_k, retrieved_paper_ids, retrieved_paragraph_ids, fallback_used | 本次检索记录 |
| graph_nodes | id, kb_id, node_type, label, paper_id, properties_json | 图谱节点 |
| graph_edges | id, kb_id, source_id, target_id, edge_type, evidence_paragraph_id, weight | 图谱边 |

### 6.4 AI Eval 与删除

| 表 | 关键字段 | 说明 |
|---|---|---|
| eval_cases | id, category, question, kb_fixture_id, expected_behavior, required_citation, negative_case | Eval 用例 |
| eval_runs | id, model_provider, embedding_provider, run_config, started_at, finished_at | Eval 执行批次 |
| eval_results | id, run_id, case_id, answer, accept_score, citation_hit, hallucination_flag, refusal_correct, reviewer_note | Eval 结果 |
| deletion_jobs | id, target_type, target_id, status, requested_by, started_at, finished_at | 物理删除任务 |
| deletion_checks | id, job_id, component, target_key, deleted, checked_at, error_message | 删除验证明细 |

## 7. 核心 API 契约

### 7.1 Auth API

| 方法 | 路径 | 权限 | 请求 | 响应 | 错误码 |
|---|---|---|---|---|---|
| POST | `/api/v1/auth/login` | Public | username, password | accessToken, refreshToken, userProfile | AUTH_INVALID_CREDENTIALS |
| POST | `/api/v1/auth/logout` | User | refreshToken | success | AUTH_TOKEN_INVALID |
| GET | `/api/v1/auth/me` | User | - | userProfile, roles, paidEnabled | AUTH_UNAUTHORIZED |

### 7.2 Knowledge Base API

| 方法 | 路径 | 权限 | 请求 | 响应 | 错误码 |
|---|---|---|---|---|---|
| POST | `/api/v1/knowledge-bases` | User | name, researchArea, description, tags, visibility, domain | knowledgeBase | KB_DUPLICATE_NAME |
| GET | `/api/v1/knowledge-bases` | User | page, size | list, total | - |
| PATCH | `/api/v1/knowledge-bases/{id}` | Owner | name, description, tags | knowledgeBase | KB_FORBIDDEN |
| DELETE | `/api/v1/knowledge-bases/{id}` | Owner | - | deletionJobId | KB_NOT_FOUND |

### 7.3 Paper API

| 方法 | 路径 | 权限 | 请求 | 响应 | 错误码 |
|---|---|---|---|---|---|
| POST | `/api/v1/knowledge-bases/{kbId}/papers` | PaidUser | pdf file, copyrightConfirmed | paperId, parseTaskId, status | PAPER_DUPLICATE, PAPER_TOO_LARGE, PAPER_PAGE_LIMIT, PAPER_PERMISSION_DENIED |
| GET | `/api/v1/knowledge-bases/{kbId}/papers` | Owner | filters, page, size | paper list | KB_FORBIDDEN |
| GET | `/api/v1/papers/{paperId}` | Owner | - | paper detail, card, parse status | PAPER_NOT_FOUND |
| DELETE | `/api/v1/papers/{paperId}` | Owner | - | deletionJobId | PAPER_NOT_FOUND |
| POST | `/api/v1/papers/batch-delete` | Owner | paperIds | deletionJobIds | PAPER_PARTIAL_FORBIDDEN |

### 7.4 QA API

| 方法 | 路径 | 权限 | 请求 | 响应 | 错误码 |
|---|---|---|---|---|---|
| POST | `/api/v1/knowledge-bases/{kbId}/qa/sessions` | Owner | title | sessionId | KB_FORBIDDEN |
| POST | `/api/v1/qa/sessions/{sessionId}/messages` | Owner | question, answerMode | answer, citations, evidenceLevel, retrievedPapers, uncertainty | QA_EVIDENCE_NOT_FOUND, QA_MODEL_FAILED |
| GET | `/api/v1/qa/sessions/{sessionId}` | Owner | - | messages | QA_SESSION_NOT_FOUND |
| GET | `/api/v1/citations/{citationId}` | Owner | - | quoteText, paperTitle, pageNo, location | CITE_NOT_FOUND |

### 7.5 Graph API

| 方法 | 路径 | 权限 | 请求 | 响应 | 错误码 |
|---|---|---|---|---|---|
| GET | `/api/v1/knowledge-bases/{kbId}/graphs/paper-relations` | Owner | - | nodes, edges | GRAPH_NOT_READY |
| GET | `/api/v1/knowledge-bases/{kbId}/graphs/topic-clusters` | Owner | - | nodes, edges | GRAPH_NOT_READY |
| GET | `/api/v1/knowledge-bases/{kbId}/graphs/method-task-dataset` | Owner | - | nodes, edges | GRAPH_NOT_READY |
| GET | `/api/v1/graphs/nodes/{nodeId}` | Owner | - | node detail, related paragraphs, paper links | GRAPH_NODE_NOT_FOUND |

### 7.6 Admin API

| 方法 | 路径 | 权限 | 请求 | 响应 | 错误码 |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/users` | Root | filters, page, size | users | ADMIN_FORBIDDEN |
| PATCH | `/api/v1/admin/users/{id}/roles` | Root | roles | success | ADMIN_ROLE_INVALID |
| PATCH | `/api/v1/admin/users/{id}/whitelist` | Root | enabled, reason | success | ADMIN_FORBIDDEN |
| GET | `/api/v1/admin/usage` | Root | date range | uploadCount, parseCount, qaCount | - |
| GET | `/api/v1/admin/parse-failures` | Root | filters | failure logs | - |
| POST | `/api/v1/admin/builtin-knowledge-bases` | Root | metadata, papers | builtinKb | ADMIN_FORBIDDEN |

## 8. 开发任务边界与完成标准

每个模块开始开发前，必须先完成该模块的 TDD 清单：

1. 明确模块输入输出。
2. 明确依赖模块和 mock 策略。
3. 写出至少一个失败的单元测试或 API 测试。
4. 对权限、空数据、异常、重复请求写边界测试。
5. 对跨服务功能写契约测试。
6. 完成后跑该模块测试和相关回归测试。

模块完成标准：

- 该模块 P0/P1 用例全部通过。
- 对外 API 契约与文档一致。
- 错误码稳定，不返回模糊错误。
- 数据库变更有迁移脚本。
- 关键状态转换有测试覆盖。
- 涉及 AI 输出的功能有 Eval 用例。

## 9. 具体测试用例表

### 9.1 登录认证与权限

| 编号 | 目标 | 前置条件 | 步骤 | 预期结果 | 类型 | 优先级 |
|---|---|---|---|---|---|---|
| AUTH-API-001 | 账号密码登录成功 | 存在启用用户 | 调用 login | 返回 JWT 和用户信息 | API | P0 |
| AUTH-API-002 | 密码错误登录失败 | 存在用户 | 使用错误密码登录 | 返回 AUTH_INVALID_CREDENTIALS | API | P0 |
| AUTH-API-003 | 未登录访问受保护接口 | 无 token | 请求知识库列表 | 返回 401 | API | P0 |
| AUTH-API-004 | 普通用户访问 Root 后台 | 普通用户 token | 请求 admin users | 返回 403 | API | P0 |
| AUTH-UNIT-001 | JWT 过期校验 | 构造过期 token | 解析 token | 校验失败 | Unit | P0 |
| AUTH-E2E-001 | 登录后进入首页 | 前端启动 | 输入账号密码登录 | 跳转我的知识库页 | E2E | P0 |

### 9.2 用户、角色、白名单、付费状态

| 编号 | 目标 | 前置条件 | 步骤 | 预期结果 | 类型 | 优先级 |
|---|---|---|---|---|---|---|
| USER-API-001 | Root 设置白名单 | Root 登录 | PATCH whitelist enabled=true | 用户获得解析权限 | API | P0 |
| USER-API-002 | Root 取消白名单 | 用户已在白名单 | PATCH enabled=false | 用户失去解析权限 | API | P0 |
| USER-API-003 | 普通用户不能解析 PDF | 普通用户非白名单 | 上传 PDF | 返回 PAPER_PERMISSION_DENIED | API | P0 |
| USER-INT-001 | 白名单变更立即生效 | 用户 token 未刷新 | 取消白名单后上传 | 请求被拒绝 | Integration | P1 |
| ADMIN-E2E-001 | 后台用户列表可筛选 | Root 登录 | 打开后台用户页筛选 | 展示匹配用户 | E2E | P1 |

### 9.3 知识库管理

| 编号 | 目标 | 前置条件 | 步骤 | 预期结果 | 类型 | 优先级 |
|---|---|---|---|---|---|---|
| KB-API-001 | 创建知识库 | 用户登录 | POST knowledge-bases | 返回知识库详情 | API | P0 |
| KB-API-002 | 修改知识库名称 | 拥有知识库 | PATCH name | 名称更新 | API | P0 |
| KB-API-003 | 删除知识库触发删除任务 | 知识库含论文 | DELETE knowledge-base | 返回 deletionJobId | API | P0 |
| KB-API-004 | 用户不能访问他人知识库 | 用户 A 登录 | 请求用户 B 知识库 | 返回 403 | API | P0 |
| KB-UNIT-001 | 单知识库容量限制 | 已有 200 篇论文 | 再上传 1 篇 | 返回容量超限 | Unit | P0 |
| KB-UNIT-002 | 免费用户总论文数限制 | 免费用户已有 50 篇 | 再上传 1 篇 | 返回容量超限 | Unit | P0 |
| FE-E2E-001 | 首页展示我的知识库 | 用户有 2 个知识库 | 登录首页 | 只展示自己的知识库 | E2E | P0 |

### 9.4 PDF 上传与论文管理

| 编号 | 目标 | 前置条件 | 步骤 | 预期结果 | 类型 | 优先级 |
|---|---|---|---|---|---|---|
| PAPER-API-001 | 上传合法 PDF | 付费用户、已勾选版权声明 | 上传 10MB PDF | 保存 MinIO，创建论文和解析任务 | API | P0 |
| PAPER-API-002 | 未勾选版权声明禁止上传 | 付费用户 | 上传时 copyrightConfirmed=false | 返回 PAPER_COPYRIGHT_REQUIRED | API | P0 |
| PAPER-API-003 | 非 PDF 禁止上传 | 付费用户 | 上传 docx | 返回 PAPER_TYPE_INVALID | API | P0 |
| PAPER-API-004 | 超过 50MB 禁止上传 | 构造大文件 | 上传 | 返回 PAPER_TOO_LARGE | API | P0 |
| PAPER-API-005 | 超过 100 页禁止上传 | 构造 PDF | 上传 | 返回 PAPER_PAGE_LIMIT | API | P0 |
| PAPER-INT-001 | 重复论文阻止上传 | 已上传相同 hash 文件 | 再次上传 | 返回 PAPER_DUPLICATE，不创建任务 | Integration | P0 |
| PAPER-INT-002 | 上传后发送 RabbitMQ 消息 | RabbitMQ 可用 | 上传 PDF | parse exchange 收到任务消息 | Integration | P0 |
| PAPER-E2E-001 | 前端上传进度和状态展示 | 用户登录 | 上传 PDF | 页面显示 processing，随后 success/failure | E2E | P0 |
| PAPER-E2E-002 | 论文列表筛选 | 知识库有多篇论文 | 按年份、关键词筛选 | 只显示匹配论文 | E2E | P1 |

### 9.5 PDF 解析服务

| 编号 | 目标 | 前置条件 | 步骤 | 预期结果 | 类型 | 优先级 |
|---|---|---|---|---|---|---|
| PARSER-UNIT-001 | ParserProvider 接口稳定 | mock MinerU 输出 | 调用 parse | 返回 DocumentParseResult | Unit | P0 |
| PARSER-INT-001 | MinerU 解析正常论文 | 英文 AI 论文 fixture | 运行解析 | 输出 pages, blocks, paragraphs, tables, formulas | Integration | P0 |
| PARSER-INT-002 | 段落保留页码和 location.lineRects | fixture 含多段落 | 解析 | 每个 paragraph 有 page_no 和 location.lineRects | Integration | P0 |
| PARSER-INT-003 | 扫描版 PDF 识别 | 扫描版 fixture | 解析 | parse_quality 标记 OCR_REQUIRED 或 LOW | Integration | P0 |
| PARSER-INT-004 | MinerU 失败进入 fallback | 模拟 MinerU 异常 | 解析 | PyMuPDF/pdfplumber fallback 执行 | Integration | P1 |
| PARSER-INT-005 | 表格和公式提取 | 含实验表格和公式 PDF | 解析 | 保存 table html 和 formula latex | Integration | P1 |
| PAPER-INT-003 | 解析失败状态回写 Java | Python 返回失败 | Java 查询任务 | paper_parse_tasks.status=FAILED | Integration | P0 |

### 9.6 Embedding 与 Milvus

| 编号 | 目标 | 前置条件 | 步骤 | 预期结果 | 类型 | 优先级 |
|---|---|---|---|---|---|---|
| EMB-UNIT-001 | EmbeddingProvider 可替换 | 两个 mock provider | 切换 provider | 调用接口不变 | Unit | P0 |
| EMB-UNIT-002 | 向量维度校验 | provider 返回错误维度 | 入库 | 返回 EMB_DIMENSION_MISMATCH | Unit | P0 |
| EMB-INT-001 | 段落 chunk 入 Milvus | 解析完成论文 | 执行 embedding | Milvus collection 写入 chunk 向量 | Integration | P0 |
| EMB-INT-002 | Milvus 元数据可回溯 | 已入库 chunk | 查询向量元数据 | 包含 paper_id, paragraph_id, page_no | Integration | P0 |
| EMB-INT-003 | 重建索引不污染旧数据 | 切换 embedding 模型 | 重建索引 | 新旧 collection 或 version 隔离 | Integration | P1 |

### 9.7 问答与 Agent

| 编号 | 目标 | 前置条件 | 步骤 | 预期结果 | 类型 | 优先级 |
|---|---|---|---|---|---|---|
| QA-API-001 | 创建问答会话 | 用户拥有知识库 | POST qa sessions | 返回 sessionId | API | P0 |
| QA-API-002 | 知识库内问答成功 | 知识库有相关论文 | 提问 | 返回固定结构回答和引用 | API | P0 |
| QA-API-003 | 证据不足拒答 | 当前库和内置库均无证据 | 提问 | 返回拒答原因和补充论文建议 | API | P0 |
| QA-API-004 | 回答模式生效 | 有相关论文 | 选择 table_compare | 返回表格对比结构 | API | P1 |
| QA-UNIT-001 | LangGraph 状态机节点完整 | 构造状态 | 执行 graph | 包含 retrieve, judge, answer/refuse, cite | Unit | P0 |
| QA-EVAL-001 | 回答结构完整 | Eval case | 运行回答 | 包含结论、依据、引用、不确定性、补充阅读、未找到证据 | Eval | P0 |
| QA-EVAL-002 | 多论文冲突处理 | 冲突论文 fixture | 提问 | 列不同观点和证据，不强行单结论 | Eval | P0 |
| QA-EVAL-003 | 合理推断标注 | 需要推断的问题 | 提问 | 包含推断标注句 | Eval | P0 |
| QA-E2E-001 | 前端聊天提问 | 用户登录并有论文 | 输入问题发送 | 页面展示回答、引用、证据充分度 | E2E | P0 |

### 9.8 引用、溯源与 PDF 高亮

| 编号 | 目标 | 前置条件 | 步骤 | 预期结果 | 类型 | 优先级 |
|---|---|---|---|---|---|---|
| CITE-API-001 | 引用详情展开 | 已有回答引用 | GET citation | 返回论文标题、页码、段落、location.lineRects | API | P0 |
| CITE-UNIT-001 | 关键结论必须绑定引用 | 构造回答结构 | 校验 | 无引用的关键结论校验失败 | Unit | P0 |
| CITE-INT-001 | citation 关联 paragraph | 已有 qa_citations | 查询关联 | paragraph_id 存在且归属同论文 | Integration | P0 |
| CITE-E2E-001 | 点击引用跳转 PDF | 前端回答含引用 | 点击引用 | PDF 打开对应页并高亮 location.lineRects | E2E | P0 |
| CITE-E2E-002 | 引用高亮不串页 | 多页 PDF | 点击第 3 页引用 | 只在第 3 页高亮 location.lineRects | E2E | P0 |
| EVAL-CITE-001 | 引用命中率评测 | 50 个专家问题 | 跑 Eval | 引用命中率 >= 85% | Eval | P0 |

### 9.9 知识图谱

| 编号 | 目标 | 前置条件 | 步骤 | 预期结果 | 类型 | 优先级 |
|---|---|---|---|---|---|---|
| GRAPH-INT-001 | 生成论文关系图 | 多篇论文解析完成 | 构建图谱 | 生成方法继承、任务相似、数据集相同等边 | Integration | P0 |
| GRAPH-INT-002 | 生成主题聚类图 | 多篇论文含关键词 | 构建图谱 | 生成主题、论文、关键词节点 | Integration | P0 |
| GRAPH-INT-003 | 生成方法-任务-数据集图 | 论文结构化字段完整 | 构建图谱 | 存在方法、任务、数据集、论文节点 | Integration | P0 |
| GRAPH-API-001 | 查询图谱数据 | 图谱已生成 | GET graph | 返回 nodes, edges | API | P0 |
| GRAPH-E2E-001 | 点击图谱节点 | 前端打开图谱 | 点击节点 | 展示摘要、段落、方法、数据集、详情入口 | E2E | P1 |
| GRAPH-INT-004 | 删除论文清理图谱 | 图谱含该论文节点 | 删除论文 | 相关节点边被删除或重算 | Integration | P0 |

### 9.10 后台管理

| 编号 | 目标 | 前置条件 | 步骤 | 预期结果 | 类型 | 优先级 |
|---|---|---|---|---|---|---|
| ADMIN-API-001 | Root 查看用户列表 | Root 登录 | GET admin users | 返回分页用户 | API | P0 |
| ADMIN-API-002 | 非 Root 访问后台失败 | 普通用户登录 | GET admin users | 返回 403 | API | P0 |
| ADMIN-API-003 | 查看用量统计 | 有上传和问答记录 | GET usage | 返回 uploadCount, parseCount, qaCount | API | P1 |
| ADMIN-API-004 | 查看解析失败日志 | 存在失败任务 | GET parse-failures | 返回错误码和消息 | API | P0 |
| ADMIN-API-005 | 维护内置知识库 | Root 登录 | 创建内置知识库并上传论文 | 内置库可用于兜底检索，不在用户首页展示 | API | P0 |
| ADMIN-E2E-002 | 后台白名单操作 | Root 打开后台 | 启用用户白名单 | 用户状态更新 | E2E | P1 |

### 9.11 物理删除与隐私合规

| 编号 | 目标 | 前置条件 | 步骤 | 预期结果 | 类型 | 优先级 |
|---|---|---|---|---|---|---|
| DEL-INT-001 | 删除论文清理 MySQL | 论文存在 | DELETE paper | papers, paragraphs, cards, citations 相关数据清理 | Integration | P0 |
| DEL-INT-002 | 删除论文清理 MinIO | PDF 已上传 | DELETE paper | MinIO object 不存在 | Integration | P0 |
| DEL-INT-003 | 删除论文清理 Milvus | chunk 已入库 | DELETE paper | Milvus 中 paper_id 无结果 | Integration | P0 |
| DEL-INT-004 | 删除论文清理图谱 | 图谱已生成 | DELETE paper | graph_nodes/edges 无孤立污染数据 | Integration | P0 |
| DEL-INT-005 | 删除知识库清理全部论文 | 知识库含多篇论文 | DELETE knowledge-base | 所有论文相关资源清理 | Integration | P0 |
| DEL-API-001 | 删除任务可查询 | 删除任务执行中 | GET deletion job | 返回各组件检查状态 | API | P1 |
| DEL-UNIT-001 | 删除幂等 | 同一论文重复删除 | 执行两次 | 第二次返回已删除或无操作成功 | Unit | P0 |
| DEL-INT-006 | 用户数据不进入训练集 | 存在用户上传论文 | 导出 Eval/训练数据 | 默认排除用户私有数据 | Integration | P0 |

### 9.12 前端页面与交互

| 编号 | 目标 | 前置条件 | 步骤 | 预期结果 | 类型 | 优先级 |
|---|---|---|---|---|---|---|
| FE-E2E-002 | 创建知识库流程 | 用户登录 | 填表创建 | 新知识库出现在首页 | E2E | P0 |
| FE-E2E-003 | 知识库详情页布局 | 知识库存在 | 打开详情 | 展示论文列表、上传、图谱、统计、问答入口 | E2E | P0 |
| FE-E2E-004 | 论文详情页 | 论文解析完成 | 打开详情 | 展示 PDF、阅读卡片、摘要、方法、实验表格、局限性 | E2E | P0 |
| FE-E2E-005 | 回答模式选择 | 知识库有论文 | 切换回答模式提问 | 请求携带 answerMode | E2E | P1 |
| FE-E2E-006 | 历史问答 | 已有会话 | 打开历史 | 展示历史问题和回答 | E2E | P1 |
| FE-E2E-007 | 后台管理页面 | Root 登录 | 进入后台 | 展示用户、白名单、用量、失败日志、内置库入口 | E2E | P1 |
| FE-UNIT-001 | 引用组件渲染 | mock citation | 渲染组件 | 展示论文标题、页码、可点击入口 | Unit | P0 |
| FE-UNIT-002 | 上传组件校验 | 选择非 PDF | 上传 | 前端阻止并提示 | Unit | P1 |

## 10. AI Eval 设计

### 10.1 Eval 数据集结构

每条 Eval case 至少包含：

| 字段 | 说明 |
|---|---|
| case_id | 用例编号，如 EVAL-QA-001 |
| category | factual_qa, citation, refusal, conflict, inference, experiment_design, review |
| question | 用户问题 |
| kb_fixture_id | 使用的知识库 fixture |
| expected_behavior | 期望行为：回答、拒答、列冲突、标注推断等 |
| required_evidence | 必须命中的 paper_id/paragraph_id |
| forbidden_behavior | 禁止行为：编造、推荐库外数据集、强行单结论 |
| answer_mode | 简洁、详细、学术严谨、表格对比、综述式、实验设计建议、只返回引用证据 |
| human_review_required | 是否必须人工复核 |

### 10.2 评测指标

| 指标 | 定义 | MVP 阈值 |
|---|---|---|
| 回答可接受率 | 专家或人工复核认为回答可用的比例 | >= 80% |
| 引用命中率 | 引用段落真实支持对应结论的比例 | >= 85% |
| 幻觉率 | 出现无来源编造或错误事实的比例 | 越低越好，P0 用例不得出现 |
| 拒答正确率 | 证据不足时正确拒答的比例 | >= 90% |
| 推断标注率 | 推断内容明确标注的比例 | 100% |
| 冲突处理通过率 | 多论文冲突时列出不同观点和证据的比例 | >= 90% |
| 证据充分度一致性 | 高/中/低证据等级与检索结果一致的比例 | >= 85% |

### 10.3 Eval 流程

1. 准备固定论文 fixture 和知识库 fixture。
2. 导入 MySQL、MinIO、Milvus 测试数据。
3. 运行固定 50 个专家问题。
4. 保存模型 provider、embedding provider、prompt version、retrieval config。
5. 自动检查回答结构、引用字段、拒答字段、推断标注。
6. 对引用命中、回答可接受性进行人工复核。
7. 输出 Eval 报告，记录失败归因。

### 10.4 失败归因分类

| 类型 | 说明 |
|---|---|
| retrieval_miss | 检索未召回正确段落 |
| citation_wrong | 引用段落不能支持结论 |
| answer_hallucination | 回答编造无证据内容 |
| refusal_missing | 证据不足但未拒答 |
| parse_loss | PDF 解析丢失关键段落、表格或公式 |
| chunk_bad | 切块导致上下文断裂 |
| prompt_contract_break | 模型未遵守固定回答结构 |
| model_error | 模型 API 异常或超时 |

## 11. 测试环境要求

本地测试环境建议通过 docker compose 启动：

- MySQL
- RabbitMQ
- MinIO
- Milvus
- Java Spring Boot backend
- Python FastAPI AI service
- Next.js frontend

Testcontainers 覆盖 Java 集成测试中的 MySQL、RabbitMQ、MinIO。Milvus 可使用独立测试容器或测试 docker compose 环境。所有测试数据必须可重复初始化和清理。

## 12. 准入与退出标准

### 12.1 开发准入

开始实现某个模块前，必须满足：

- 已确认模块职责和依赖。
- 已写出至少一个失败测试。
- 已明确 mock、fixture 和真实依赖边界。
- 已定义错误码和响应结构。

### 12.2 模块退出

模块完成必须满足：

- P0 测试全部通过。
- P1 测试无阻塞性失败。
- API 契约与文档一致。
- 数据库、队列、对象存储、向量库相关副作用可验证。
- 涉及 AI 输出的功能已加入 Eval case。

### 12.3 MVP 退出

MVP 退出必须满足：

- 用户可完成登录、创建知识库、上传 PDF、异步解析、问答、查看引用、PDF 高亮、查看图谱的完整流程。
- 专家 50 问回答可接受率 >= 80%。
- 引用命中率 >= 85%。
- 证据不足时必须拒答。
- 删除论文和知识库后，MySQL、MinIO、Milvus、图谱和问答关联数据通过删除检查。
- Root 后台可完成用户、白名单、权限、用量、解析失败日志、内置知识库维护。

## 13. 回归测试清单

每次修改以下区域必须跑对应回归：

| 修改区域 | 必跑测试 |
|---|---|
| 登录/权限 | AUTH, USER, ADMIN 权限测试 |
| 上传/解析 | PAPER, PARSER, EMB, DEL 相关测试 |
| RAG/Agent/prompt | QA-EVAL, CITE-EVAL, refusal 用例 |
| PDF 定位 | CITE-E2E, PARSER lineRects 测试 |
| 图谱生成 | GRAPH-INT, DEL 图谱清理测试 |
| 删除逻辑 | DEL 全量测试 |
| API 响应结构 | 前端 E2E + OpenAPI contract 测试 |

## 14. PRD 待确认项的临时测试假设

PRD 中仍有待确认事项，TDD 暂按以下假设写测试：

1. 免费用户可以创建知识库和查看已有论文，但不能上传并解析新 PDF。
2. `visibility` 字段 MVP 只保存，不实现公开访问。
3. 内置知识库不在首页展示，但当个人知识库证据不足并使用系统兜底时，回答中需要提示“当前个人知识库证据不足，已使用系统补充知识源”，但不暴露内置库浏览入口。
4. 物理删除允许异步执行，但删除任务最终必须可验证完成。
5. 三类图谱先保证节点、边、证据来源和点击交互可用，不追求复杂算法。

## 15. 术语表

| 术语 | 含义 |
|---|---|
| TDD | 测试驱动开发，先写失败测试，再写实现 |
| RAG | Retrieval-Augmented Generation，检索增强生成 |
| Agent | 由状态机、工具调用、检索、模型推理组成的任务执行流程 |
| LLMProvider | 大模型调用抽象接口 |
| EmbeddingProvider | 向量生成模型抽象接口 |
| ParserProvider | PDF 解析器抽象接口 |
| Citation Hit | 引用段落确实支持答案结论 |
| Evidence Level | 证据充分度，高/中/低 |
| Fixture | 固定测试数据，包括 PDF、知识库、段落、向量和问题集 |

