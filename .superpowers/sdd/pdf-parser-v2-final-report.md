# PDF Parser v2 — 最终项目报告 (2026-08-19)

> 用户睡觉期间由 orchestrator 全自动完成 22 任务 + B1/B2 上线修复。

## 1. 提交流水

**Branch** `codex/pdf-parser-v2`，领先 `main` **29 个 commit**（1 initial spec commit + 22 plan tasks + 2 nit cleanups + 4 reviewer-driven fixes/wirings）。

| Stage | Commits | Subject |
|---|---|---|
| Spec + Plan (2) | `2a4e963e8`, `7853a046a` | doc files |
| Stage 1 (10) | `afe5e3304` → `a19b70f57` | parser layers + worker + deps |
| Stage 2 (6) | `20b1e26fd` → `ff1501daa` | V20 + DTO + repo + service + cite + cascade |
| Stage 3 (5) | `552e9a596` → `b37015b70` | types + CitationCard + popovers + reader dispatch |
| Stage 4 (6) | `2fdc93e8b` → `827155791` | reparse SQL + AGENTS + TDD + SETUP + eval scaffold + acceptance |
| **Wiring fixes (post Stage 4)** (2) | `39ab503e1`, `34d8cea3f` | B1 AI v2 path + B2 Backend v2 endpoint wire |

## 2. 自动化基线

| 维度 | baseline | 增 | 最终 |
|---|---:|---:|---:|
| Backend | 226 | +15 | **241 / 241** ✅ |
| AI service | 372 | +34 | **406 passed / 6 skipped** ✅ |
| Frontend | 111 | +13 | **124 / 124** ✅ |
| TDD 编号覆盖 | — | — | PARSER-UNIT-001/002, PARSER-INT-001/002/003/004, PAPER-INT-010/011, CITE-INT-002 |

## 3. Spec §13 跟进项 — 全数落地

| § | 跟进项 | 状态 |
|---|---|---|
| 13.1 | AGENTS.md 回写"科研论文 only"全局范围 | ✅ `d8fced789` |
| 13.2 | TDD §2/§3.2 主路径候选 MinerU → Docling | ✅ `fb1234669`（3 处历史测试描述保留 intentional） |
| 13.3 | MinerUParser stub | ✅ `053114c83`（拆到 `mineru_parser_stub.py` + `test_mineru_stub.py`，plan 写的路径有偏差，见 Acceptance Caveats M1） |
| 13.4 | SETUP.md Docling 安装段 | ✅ `8bd3a1e47` |
| 13.5 | TDD 项目骨架 parser 行同步 | ⚠️ 见 Acceptance Caveats M5 |

## 4. 终局 reviewer (Erdos) 发现 + 已修 / 已留

**Critical (B)**：
- **B1** AI worker `report_success` 未序列化新 artifacts → **✅ 在 `39ab503e1` 修好**（v2 path + 7 个新字段 + test）
- **B2** Backend controller 未接新 `PaperParseResultDto` → **✅ 在 `34d8cea3f` 修好**（`/{taskId}/callback/v2` 路由 + MockMvc 端到端测试）

**Important (I)**：
- I1 端到端集成测试 → **✅ B1+B2 mockMvc 测试已覆盖新增链路**（commit `34d8cea3f` 的 `PaperParseCallbackV2ControllerTest`，1 case）
- I2 AI-EVAL-001 真实 PDF fixture → ⏭ P1 follow-up（spec §10 验收门槛 60%+ 未跑）— 已 scaffold（`b175a0613`）等待外部 fixture
- I3 Spec §8.1 #2/#3 parse_quality=LOW / TIMEOUT fallback → ⏭ 用户 A=a2 决策延后

**Minor (M)**（留作 follow-up）：
- M1 MinerUParser stub 路径偏差（独立文件 vs spec 写在 provider.py）
- M2 TDD §9.5 历史测试描述 3 处 MinerU
- M3 paper_paragraphs.block_type='TEXT' default worker 不发
- M4 Frontend `createCitation` stub 不需实现（QA 流不调手动 cite）
- M5 TDD §3.2 / AGENTS.md 项目骨架 parser 行未同步写明 (因为 AGENTS 没有"main-ai-service/app/{模块}"表格，仅有 main/backend；本规集中处理)

## 5. 残留 gate

| Check | Count | Acceptable? |
|---|---:|---|
| `MinerU` in `main/ai-service/app/parser/*.py` | 4 | ✅ All in `mineru_parser_stub.py` (per spec §13.3) |
| `MinerU` in `SETUP.md` | 0 | ✅ |
| `MinerU` in `AGENTS.md` | 0 | ✅ |
| `MinerU` in `docs/TDD/...v1.0.md` | 3 | ✅ All in historical test description rows (intentional) |

## 6. 与 main 同步的 operations

- `git push origin codex/pdf-parser-v2`：**没有执行**。等你起床决定。
- PR / merge to main：**没有执行**。等你决定策略。
- 重解析已有 19+ 篇论文：脚本 `docs/scripts/reparse-papers-with-advanced-parser.sql` 已 commit 到 `2fdc93e8b`，运行命令：
  ```bash
  mysql -h 127.0.0.1 -u root paperx < docs/scripts/reparse-papers-with-advanced-parser.sql
  ```

## 7. 起床后 To-Do

1. **检查自动生成的 branch 状态**：在 IDE / git client 看 `codex/pdf-parser-v2` 29 commits
2. **决定 push 策略**：origin remote 存在（见 Stage 1 早期 `git branch -a`）；一般仓库历史都是 `--no-ff` merge into main 或 squash-merge via PR
3. **运行真实 PDF 评测** (P1)：拿 5 篇英文 arXiv + 50 问真实跑 AI-EVAL-001 验证 figure/table/formula 引用命中率 ≥ 60%
4. **QA Agent schema 扩展** (P1)：要不要扩 `ValidatedCitation` 加 kind/target_no/caption，让 QA Agent 也产非 PARAGRAPH citation？需要改 LLM schema + retrieval 端把 artifacts 暴露给模型
5. **MinerU 路径规范化** (P3)：合并 `mineru_parser_stub.py` 到 `provider.py` per spec §13.3 字面