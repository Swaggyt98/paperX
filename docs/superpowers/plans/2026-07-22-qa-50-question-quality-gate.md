# PaperX QA 50 问专家质量门禁 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 用知识库 `3019` 的真实检索与模型链路执行 50 个经核对问题，生成可人工确认的逐题报告，并按 TDD 阈值给出可重复计算的门禁结论。

**Architecture:** 保留现有七问 offline smoke；在同一 Eval 模块增加 live runner，直接复用生产 `Settings`、`get_retrieval_service()`、`OpenAICompatibleLLMProvider` 和 `AgentWorkflow`。真实执行报告保留回答、引用、检索映射、证据等级、错误与耗时；人工评分是独立 JSON，应用后只重新汇总，不重新调用模型。

**Tech Stack:** Python 3.11、Pydantic、LangGraph、Milvus、SentenceTransformers、OpenAI-compatible Chat Completions、pytest。

## Global Constraints

- 评测集必须恰好包含 50 个经审阅问题，知识库固定为 `3019`。
- 阈值固定为：回答可接受率 `>= 80%`、引用命中率 `>= 85%`、拒答正确率 `>= 90%`、推断标注率 `= 100%`、冲突处理通过率 `>= 90%`、证据充分度一致性 `>= 85%`。
- Codex 只完成逐题初审；用户确认人工评分前不得将 QA MVP 标记为“已完成”。
- 不记录 API Key，不把大段论文原文写入题集或提交到 Git。
- 真实 runner 必须复用生产检索和 Agent 组件，不复制第二套问答逻辑。
- 单题失败必须被记录并继续执行；不得为通过门禁增加产品逻辑之外的重试。
- 现有七问 offline smoke 行为和 CLI 必须保持兼容。

---

### Task 1: 补齐人工评分完整性与真实报告模型

**Files:**
- Modify: `main/ai-service/app/eval/qa_models.py`
- Modify: `main/ai-service/app/eval/qa_runner.py`
- Test: `main/ai-service/tests/test_qa_eval.py`

**Interfaces:**
- Consumes: `QaEvalCase`、`QaEvalResult`、`AgentResult`。
- Produces: `QaEvalObservation`、`QaEvalRunMetadata`、`QaEvalReport`，以及严格的 `apply_human_review()` 完整性校验。

- [ ] **Step 1: 写人工评分不完整时门禁失败的测试**

```python
def test_quality_gate_requires_review_for_every_case() -> None:
    results = fifty_results_without_human_metrics()
    results[0] = results[0].model_copy(update={
        "acceptable": True,
        "citation_hit": True,
        "evidence_level_consistent": True,
    })
    summary = summarize(results)
    assert summary.human_review_complete is False
    assert summary.quality_gate_passed is False
```

- [ ] **Step 2: 运行测试并确认 RED**

Run: `D:\anaconda3\envs\paperx-ai\python.exe -m pytest tests/test_qa_eval.py::test_quality_gate_requires_review_for_every_case -q`

Expected: FAIL，因为 `QaEvalSummary` 尚无 `human_review_complete`。

- [ ] **Step 3: 实现最小报告模型与完整性计算**

在 `qa_models.py` 增加：

```python
class QaEvalRunMetadata(BaseModel):
    knowledge_base_id: int
    model: str
    llm_host: str
    embedding_model: str
    prompt_version: str
    retrieval_top_k: int
    started_at: str


class QaEvalObservation(BaseModel):
    case_id: str
    status: Literal["ANSWERED", "REFUSED", "FAILED"]
    answer: str
    citations: list[dict[str, object]]
    retrieval_chunk_ids: list[str]
    evidence_level: str | None
    error_code: str | None
    elapsed_ms: int


class QaEvalReport(BaseModel):
    metadata: QaEvalRunMetadata
    observations: list[QaEvalObservation]
    results: list[QaEvalResult]
    summary: QaEvalSummary
```

在 `QaEvalSummary` 增加 `human_review_complete: bool`。只有全部 50 题都有 `acceptable` 和 `evidence_level_consistent`，且全部非拒答题都有 `citation_hit`、全部冲突题已人工确认 `behavior_correct` 时才为 `True`；把该布尔值加入 `quality_gate_passed`。

- [ ] **Step 4: 允许人工评分覆盖冲突处理并拒绝缺失评分**

`apply_human_review()` 接受四个布尔字段：

```python
("acceptable", "citation_hit", "evidence_level_consistent", "behavior_correct")
```

增加 `require_complete=True` 参数；启用时要求评分文件覆盖全部 case，并按类别提供所需字段，否则抛出 `ValueError`。

- [ ] **Step 5: 运行 Task 1 测试并确认 GREEN**

Run: `D:\anaconda3\envs\paperx-ai\python.exe -m pytest tests/test_qa_eval.py -q`

Expected: 全部通过，七问 offline smoke 测试保持兼容。

---

### Task 2: 增加可断点续跑的真实 50 问 CLI

**Files:**
- Modify: `main/ai-service/app/eval/qa_runner.py`
- Test: `main/ai-service/tests/test_qa_eval.py`
- Modify: `SETUP.md`
- Modify: `.gitignore`

**Interfaces:**
- Consumes: `get_agent_workflow()`、`Settings`、`QaEvalCase`。
- Produces: `run_live(case_path, knowledge_base_id, session_id_base, output_path) -> QaEvalReport`。

- [ ] **Step 1: 写真实 runner 使用固定知识库、递增 session 且单题失败继续的测试**

```python
def test_live_run_records_failure_and_continues(tmp_path) -> None:
    workflow = RecordingWorkflow(fail_on_case="EVAL-050-002")
    report = run_live_cases(
        cases=three_cases(),
        workflow=workflow,
        knowledge_base_id=3019,
        session_id_base=900000,
        metadata=test_metadata(),
    )
    assert workflow.calls == [
        (900001, 3019),
        (900002, 3019),
        (900003, 3019),
    ]
    assert [item.status for item in report.observations] == ["ANSWERED", "FAILED", "ANSWERED"]
```

- [ ] **Step 2: 运行测试并确认 RED**

Run: `D:\anaconda3\envs\paperx-ai\python.exe -m pytest tests/test_qa_eval.py::test_live_run_records_failure_and_continues -q`

Expected: FAIL，因为 `run_live_cases` 尚不存在。

- [ ] **Step 3: 实现逐题执行、脱敏元数据和原子保存**

`run_live_cases()` 对每题计时，捕获异常为 `FAILED` observation，继续下一题。每题完成后把报告写到同目录临时文件，再用 `Path.replace()` 原子替换目标报告。恢复运行时按 `case_id` 读取已有 observation，只执行未完成题；已经记录的 `FAILED` 不自动覆盖，显式 `--retry-failed` 才重跑。

元数据取值：

```python
settings = Settings()
metadata = QaEvalRunMetadata(
    knowledge_base_id=args.knowledge_base_id,
    model=settings.llm_model,
    llm_host=urlparse(settings.llm_base_url).hostname or "",
    embedding_model=settings.embedding_model,
    prompt_version="qa-agent-v1-2026-07-22",
    retrieval_top_k=settings.qa_retrieval_top_k,
    started_at=datetime.now(timezone.utc).isoformat(),
)
```

- [ ] **Step 4: 扩展 CLI，保持 offline 兼容**

新增互斥模式：

```text
--offline
--live --knowledge-base-id 3019 --session-id-base 900000 --output <path>
--score-report <raw-report> --review-path <review.json> --output <scored-report> --require-quality-gate
```

`--live` 调用生产 `get_agent_workflow()`；`--score-report` 不调用模型，只把人工评分应用到原始报告。

- [ ] **Step 5: 运行 Task 2 测试与 offline CLI**

Run: `D:\anaconda3\envs\paperx-ai\python.exe -m pytest tests/test_qa_eval.py -q`

Run: `D:\anaconda3\envs\paperx-ai\python.exe -m app.eval.qa_runner fixtures/qa_eval_cases.json --offline`

Expected: 测试和七问 CLI 都通过。

- [ ] **Step 6: 在 SETUP.md 记录真实门禁命令、数据外发和本地报告规则**

在 `.gitignore` 增加 `main/ai-service/eval-results/`。在 `SETUP.md` 说明真实运行会把检索到的知识库内容发送给 `.env` 配置的模型供应商；报告保存在该 Git 忽略目录，不得提交原始回答或论文引文。

---

### Task 3: 构建并核对知识库 3019 的 50 问集

**Files:**
- Create: `main/ai-service/fixtures/qa_eval_50_cases.json`
- Test: `main/ai-service/tests/test_qa_eval.py`

**Interfaces:**
- Consumes: `QaEvalCase` schema、知识库 `3019` 的 9 篇论文和段落/检索记录。
- Produces: 恰好 50 条、case ID 唯一、类别配比固定的专家题集。

- [ ] **Step 1: 写题集契约测试并确认 RED**

```python
def test_reviewed_50_case_fixture_has_required_distribution() -> None:
    cases = load_cases(FIXTURES / "qa_eval_50_cases.json")
    assert len(cases) == 50
    assert len({case.case_id for case in cases}) == 50
    assert Counter(case.category for case in cases) == {
        "factual_qa": 12,
        "citation": 8,
        "conflict": 6,
        "inference": 6,
        "experiment_design": 6,
        "review": 6,
        "refusal": 6,
    }
    assert all(case.kb_fixture_id == "kb-3019" for case in cases)
```

Run: `D:\anaconda3\envs\paperx-ai\python.exe -m pytest tests/test_qa_eval.py::test_reviewed_50_case_fixture_has_required_distribution -q`

Expected: FAIL，因为 fixture 尚不存在。

- [ ] **Step 2: 只读核对题目证据**

利用 `paper_paragraphs`、已有 `qa_citations` 和真实检索结果核对问题。事实和引用题填写至少一个真实 `required_evidence` chunk；拒答题必须明确超出计算机视觉自监督论文范围。禁止使用未核对的精细表格数值。

- [ ] **Step 3: 写入 50 问 fixture**

case ID 使用 `EVAL-3019-001..050`。七类数量严格按设计分布；七种回答模式均至少出现一次。`forbidden_behavior` 只写可客观检查的越界结论，不写大段原文。

- [ ] **Step 4: 运行 fixture 契约测试和完整 AI 单测**

Run: `D:\anaconda3\envs\paperx-ai\python.exe -m pytest tests/test_qa_eval.py -q`

Run: `D:\anaconda3\envs\paperx-ai\python.exe -m pytest -q`

Expected: 全部通过。

---

### Task 4: 执行、初审、用户确认并更新完成状态

**Files:**
- Create locally, do not commit: `main/ai-service/eval-results/qa-3019-<timestamp>-raw.json`
- Create locally, do not commit: `main/ai-service/eval-results/qa-3019-<timestamp>-review.json`
- Create locally, do not commit: `main/ai-service/eval-results/qa-3019-<timestamp>-scored.json`
- Modify after user confirmation: `AGENTS.md`
- Modify after user confirmation: `docs/superpowers/plans/2026-07-20-qa-agent-mvp.md`
- Modify after user confirmation: `docs/superpowers/plans/2026-07-22-qa-50-question-quality-gate.md`

**Interfaces:**
- Consumes: live CLI、50 问 fixture、用户授权的数据外发和人工确认。
- Produces: 可复核原始报告、人工评分、最终指标和项目完成状态。

- [ ] **Step 1: 启动依赖并做单题预检**

确认 Milvus 可用且 `.env` 中模型配置存在。先用 fixture 第一题执行 live runner；若出现 401/403/429、Milvus 不可用或输出契约失败，停止整轮并报告，不消耗其余 49 次调用。

- [ ] **Step 2: 执行 50 问并保留原始报告**

```powershell
cd E:\paperX\main\ai-service
D:\anaconda3\envs\paperx-ai\python.exe -m app.eval.qa_runner `
  fixtures/qa_eval_50_cases.json `
  --live `
  --knowledge-base-id 3019 `
  --session-id-base 93019000 `
  --output eval-results/qa-3019-<timestamp>-raw.json
```

Expected: 50 条 observation；单题失败被保留但命令完成整轮。

- [ ] **Step 3: Codex 逐题初审**

对每题核对回答与引用定位，填写 `acceptable`、`citation_hit`、`evidence_level_consistent`；冲突题额外填写 `behavior_correct`，并写一句不参与 runner 计算的 `review_note`。不得修改原始回答。

- [ ] **Step 4: 离线汇总并执行门禁**

```powershell
D:\anaconda3\envs\paperx-ai\python.exe -m app.eval.qa_runner `
  fixtures/qa_eval_50_cases.json `
  --score-report eval-results/qa-3019-<timestamp>-raw.json `
  --review-path eval-results/qa-3019-<timestamp>-review.json `
  --output eval-results/qa-3019-<timestamp>-scored.json `
  --require-quality-gate
```

Expected: 只有全部评分完整且六项阈值通过时 exit 0。

- [ ] **Step 5: 交付用户最终确认**

提供逐题评分表和汇总指标。用户确认前保持“质量验收待完成”；用户修改任一评分后重新运行 Step 4，不重新调用模型。

- [ ] **Step 6: 用户确认后更新项目进度并执行全量验证**

若门禁通过，把 QA MVP 更新为“已完成”，记录模型、Embedding、Prompt、`topK`、运行日期和各项指标；若失败，记录失败指标与代表性 case，保持未完成状态。

Run: `D:\anaconda3\envs\paperx-ai\python.exe -m pytest -q`

Run: `mvn test -q`（目录 `main/backend`）

Run: `npx vitest run` 与 `npm run build`（目录 `main/frontend`）

Expected: AI、Backend、Frontend 测试及生产构建全部通过。

---

## Self-Review

### Spec Coverage

- 50 问数量、七类分布、知识库 `3019`：Task 3。
- 真实生产工作流、运行元数据、失败继续、断点续跑：Task 2。
- 自动评分、完整人工评分和不重新调用模型：Tasks 1、4。
- Codex 初审、用户最终确认：Task 4。
- 固定六项阈值和诚实更新项目状态：Global Constraints、Task 4。
- 隐私与数据外发边界：Global Constraints、Tasks 2、3。

### Placeholder Scan

计划中的所有实现步骤均已定义。运行报告文件名中的 `<timestamp>` 是执行时生成的 ISO 基本格式时间戳，不是待设计内容。

### Type Consistency

- `QaEvalObservation`、`QaEvalRunMetadata`、`QaEvalReport` 在 Task 1 定义，由 Tasks 2 和 4 使用。
- `run_live_cases()` 负责内存执行，CLI `--live` 负责构造生产 workflow 和持久化。
- 原始报告与人工评分分离，`--score-report` 只重新汇总，不触发模型调用。

## 2026-07-22 执行结果与产品决定

- 真实 50 问、完整 Codex 复核和 scored 报告已完成，`human_review_complete=true`、`quality_gate_passed=false`。
- 指标为：可接受率 78%、引用命中率 75%、正确拒答 100%、推断声明 83.33%、冲突处理 83.33%、证据等级一致 100%。
- 用户确认现阶段只以确定性程序逻辑和主链路正确性作为 QA/Agent 子模块 MVP 的完成标准，专家质量优化延期；不得把这项范围调整表述为 TDD 专家阈值已经通过。
- 最新回归为 AI `299 passed, 1 skipped`、Backend `84/84`、Frontend `35/35`，生产构建通过。
- 运行明细见 `.superpowers/sdd/qa-50-quality-gate-run-report.md`；Git 忽略的原始报告、逐题复核与 scored 报告保留在 `main/ai-service/eval-results/`。
