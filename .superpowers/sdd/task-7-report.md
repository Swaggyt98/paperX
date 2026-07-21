# Task 7 Report: QA Eval smoke runner

Date: 2026-07-21

## Status

Implemented and verified. The runner evaluates the seven fixed personal-knowledge-base smoke cases with an injected workflow; its CLI uses an explicit deterministic offline fake and does not contact an LLM, Milvus, or the network.

## Files

- `main/ai-service/app/eval/qa_models.py`: typed Eval case, result, and summary models.
- `main/ai-service/app/eval/qa_runner.py`: pure loading, scoring, aggregation, JSON reporting, and offline smoke CLI.
- `main/ai-service/fixtures/qa_eval_cases.json`: one stable case for each required category.
- `main/ai-service/tests/test_qa_eval.py`: Eval model, deterministic scoring, refusal/inference, metric, and fixture coverage.
- `AGENTS.md`: accurate QA/Agent progress update.

## RED / GREEN evidence

- RED: `conda run -n paperx-ai python -m pytest tests/test_qa_eval.py -q` failed during collection with `ModuleNotFoundError: No module named 'app.eval.qa_models'`, before production Eval code existed.
- GREEN: `conda run -n paperx-ai python -m pytest tests/test_qa_eval.py tests/test_agent_graph.py -q` completed with `8 passed`.
- Full: `conda run -n paperx-ai python -m pytest -q` completed with `102 passed, 1 skipped`; the existing FastAPI/httpx and pymilvus/pkg_resources deprecation warnings remain non-blocking.

## Smoke evidence

`conda run -n paperx-ai python -m app.eval.qa_runner fixtures/qa_eval_cases.json --offline` exited `0` and emitted JSON in fixture order. Sample summary: `total=7`, all automatic rates (`structure_complete`, citation labels, required evidence, forbidden-behavior-free, refusal correctness, inference notice) were `1.0`; unset human `acceptable` and `citation_hit` metrics remained `null` and therefore did not enter their denominators.

## Self-review

- Fixed headings are checked in exact order; citation labels and required chunk IDs are checked separately.
- Empty required evidence succeeds only as an empty subset; empty result sets and absent human reviews return `null` rates, avoiding division by zero and false failures.
- Human thresholds are stable at 80% acceptable and 85% citation hit, but only evaluate when corresponding reviews exist.
- Fixture order is preserved, JSON keys are stable, and CLI exit is nonzero for a failed automatic rule or an evaluated human threshold.
- No evaluation framework, database, dashboard, network client, LLM, Milvus, or fallback scoring was added.

## Concerns

No blocking concerns. The seven-case fixture is intentionally a deterministic smoke suite; the separate reviewed 50-question dataset remains the required final quality gate.

## Review-fix evidence

- RED: after adding the review regressions, `conda run -n paperx-ai python -m pytest tests/test_qa_eval.py -q` failed during collection because `build_offline_workflow` did not yet exist.
- GREEN: `conda run -n paperx-ai python -m pytest tests/test_qa_eval.py tests/test_agent_graph.py -q` completed with `16 passed`.
- Full: `conda run -n paperx-ai python -m pytest -q` completed with `110 passed, 1 skipped`; only the existing FastAPI/httpx and pymilvus/pkg_resources deprecation warnings remain.
- Canonical smoke: `conda run -n paperx-ai python -m app.eval.qa_runner fixtures/qa_eval_cases.json --offline` exited `0` with all automatic rates at `1.0`.
- Negative coverage: tests prove duplicate citation labels/chunks, labels outside conclusion/evidence, malformed headings, reordered fixture input, and failed automatic metrics are rejected; the final case exits nonzero.

## Review-fix architecture note

The offline runner now compiles the existing Task 2 `AgentWorkflow` with `AgentNodes`, then executes `retrieve -> judge -> answer/refuse -> cite`. Its deterministic retrieval and Provider adapters use `(case_id, category, question)` fixture keys and construct only `SearchHit`, `EvidenceJudgment`, and `AnswerDraft` values; they do not construct successful `AgentResult` objects or access a model, Milvus, network, or download. The CLI accepts only the canonical ordered ID/category fixture and returns a clear nonzero argument error for unsupported input.

## Second review-fix evidence

- RED: `conda run -n paperx-ai python -m pytest tests/test_qa_eval.py -q` produced 19 expected failures before implementation: `behavior_correct`/summary fields were absent, non-refusal behavior contracts were not evaluated, and canonical validation accepted altered fields. Windows Conda required `PYTHONIOENCODING=utf-8` to print the Chinese failure output without its own GBK forwarding error.
- GREEN: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m pytest tests/test_qa_eval.py tests/test_agent_graph.py -q` completed with `32 passed`.
- Full: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m pytest -q` completed with `126 passed, 1 skipped`; only the existing FastAPI/httpx and pymilvus/pkg_resources deprecation warnings remain.
- Canonical smoke: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m app.eval.qa_runner fixtures/qa_eval_cases.json --offline` exited `0`. All seven results had `behavior_correct=true` and the JSON summary reported `behavior_correct_rate=1.0`.

## Second review-fix architecture note

Every `expected_behavior` now has a deterministic positive contract and contributes to the CLI automatic gate: factual answers require `Dataset A`; citation answers require the fixed limitation statement and cited evidence; conflicts require both `观点 A：` and `观点 B：`; experiments require `Baseline：`/`数据集：`/`消融：`; reviews require `路线 1：`/`路线 2：`; inference requires the fixed notice; refusal requires the stable refusal result. The canonical contract validates every ordered JSON field. The offline corpus and drafts are static code definitions independent of `QaEvalCase`; retrieval selects by an explicit `kb_fixture_id -> knowledge_base_id` map and checks the question only secondarily. Shared chunk IDs carry fixture-specific hit context for the fake Provider, so they cannot cause cross-knowledge-base draft reuse.

## Third review-fix evidence

- Regression diagnosis: at `6f55168`, `test_offline_cli_returns_nonzero_when_an_automatic_rule_fails` passed despite its mock lacking `behavior_correct_rate` because `structure_complete_rate=0.0` made `all()` short-circuit before the missing key was read. The test now supplies `behavior_correct_rate=1.0`, preserving its original failure condition, and a separate regression uses `behavior_correct_rate=0.0`.
- RED: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m pytest tests/test_qa_eval.py -q` failed with four targeted regressions before implementation: a marker in suggested reading was accepted, conflict/review labels were not bound to their own claims, and generic `run()` leaked offline IDs.
- GREEN: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m pytest tests/test_qa_eval.py tests/test_agent_graph.py -q` completed with `38 passed`.
- Full: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m pytest -q` completed with `132 passed, 1 skipped`; only the existing FastAPI/httpx and pymilvus/pkg_resources deprecation warnings remain.
- Canonical smoke: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m app.eval.qa_runner fixtures/qa_eval_cases.json --offline` exited `0`, with every case `behavior_correct=true` and `behavior_correct_rate=1.0`.

## Third review-fix architecture note

Behavior markers are now read only from the parsed `结论` and `依据` sections; the inference notice is restricted to `结论`. Conflict viewpoints and review routes bind their first and second required chunk labels to their respective marker lines. Experiment baseline, dataset, and ablation lines each require a required label, and all required labels must appear on these lines. The deterministic offline drafts carry the same explicit line-level labels. Public `run()` again invokes workflows with generic `(index, index)` identity, while only `run_offline()` uses the explicit offline session/knowledge-base resolver.
