# Final Review Fix: Production Answer-Mode Contracts

Date: 2026-07-21

## Scope

- Added explicit production Prompt instructions for all seven answer modes.
- Added deterministic post-generation validation for table, experiment-design,
  review, evidence-only, inference, and conflict structures.
- Preserved the existing explicit LangGraph workflow and structured
  `AnswerDraft` contract.

## Root Cause

The selected answer mode was previously passed to the LLM only as a wire value.
The production Prompt did not define per-mode behavior, while `cite` only checked
one direction of the inference notice and whether non-empty experiment sections
had citations. The seven modes therefore lacked enforceable production
contracts even though the smoke Eval had category-specific fixtures.

## TDD Evidence

RED:

- Initial focused run: `20 failed, 31 passed`.
- Boundary follow-up (table without a data row; extra uncited experiment
  recommendation): `2 failed, 41 passed`.
- Failures were the expected missing Prompt/validation behaviors.

GREEN:

- Focused: `53 passed`.
- AI full suite: `162 passed, 1 skipped`.
- Full suite emitted two pre-existing third-party deprecation warnings from
  Starlette/httpx and pymilvus/pkg_resources.

## Deterministic Validation Boundaries

- `table_compare`: requires a cited Markdown table with header, delimiter, and
  at least one data row.
- `experiment_design`: requires non-empty cited Baseline, Dataset, and Ablation
  sections (English or Chinese headings); any additional non-empty recommendation
  must also cite retrieved evidence.
- `review`: requires a non-empty cited technical-route section.
- `evidence_only`: requires the exact minimal conclusion, evidence/source-excerpt
  sections with citations, and no suggested-reading content or synthesis section.
- Inference: `contains_inference` and the fixed notice must agree in both
  directions.
- Conflict/consistency questions: require at least two separately cited sections
  backed by different retrieved papers.

These checks intentionally validate structure and provenance only. Semantic
answer quality remains a real-model/manual Eval gate.

## Offline Smoke Compatibility

The Task 7 offline provider still executes the real production graph. Its three
static answer drafts for conflict/table comparison, experiment design, and review
were minimally reshaped to satisfy the production contracts. Eval metrics,
scoring, canonical fixture validation, and CLI behavior were not changed.

## Review Follow-up

The production contracts were tightened after review:

- The Prompt now states both inference directions explicitly.
- Baseline, Dataset, and Ablation must map to three different cited section
  indexes; a composite heading cannot satisfy all three.
- Conflict detection covers the reviewed Chinese and English markers only when
  the question also provides multi-paper/study or explicit comparison context.
  Statistical or operational uses such as `consistent estimator` do not trigger
  the multi-paper contract.
- Evidence-only output now requires exactly one normalized exact-whitelist
  heading, no suggested reading, no unsupported parts, and the fixed minimal
  conclusion.
- Pydantic structured-output failures and LangChain `OutputParserException` are
  converted to `InvalidAgentOutput`; transport failures remain model failures.
- Citations for Markdown-table sections render on a separate non-table line.

Follow-up TDD evidence:

- Initial RED: `12 failed, 76 passed`.
- Conflict-trigger audit RED: seven missing-marker cases failed while six
  existing markers triggered correctly.
- Context tightening RED: two non-comparative `consistent` cases failed.
- Final focused GREEN: `104 passed`.
- Final AI full-suite GREEN: `199 passed, 1 skipped` with the same two existing
  third-party deprecation warnings.

## Review Follow-up 2

- Conflict detection now includes `矛盾`, `contradict`, and `contradiction`.
  English consistency detection uses explicit comparative syntax rather than the
  mere co-occurrence of `papers`/`studies` and `consistent`; English and Chinese
  `consistent estimator` questions remain ordinary questions.
- Evidence-only keeps exactly one exact-whitelist section for ordinary questions.
  Conflict/consistency questions instead require at least two exact-whitelist
  evidence sections, each sourced from one paper; the existing conflict check
  still requires at least two distinct papers overall.
- Markdown table parsing ignores escaped `\|` inside a cell while continuing to
  reject real column-count mismatches.

Third-round TDD evidence:

- RED: `10 failed, 97 passed` across Prompt, escaped-table, evidence/conflict,
  contradiction, explicit-consistency, and estimator false-positive cases.
- Focused GREEN: `107 passed`.
- AI full-suite GREEN: `217 passed, 1 skipped` with the same two existing
  third-party deprecation warnings.
- No offline fixture, Eval metric, dependency, or LangGraph topology change was
  required.

## Review Follow-up 3: Structured Conflict Judgment

- Replaced the failed question-regex conflict enforcement with structured
  `EvidenceJudgment.conflict_views` from the judge node.
- Added `ConflictView(chunk_ids)` validation: no single view, no unknown chunks,
  no irrelevant chunks, no mixed-paper view, no duplicate/overlapping groups,
  and at least two distinct papers.
- `AgentNodes.answer` now passes validated conflict views to the provider, and
  the answer prompt includes explicit structured conflict-view context.
- `cite` enforces separate sections only when structured conflict views exist;
  ordinary questions that merely mention "conflicting objectives" are no longer
  forced into conflict output.
- `evidence_only` keeps one section for ordinary questions and requires exactly
  one minimal evidence/quote/source section per structured conflict paper.
- Markdown table splitting now treats `|` as escaped only when preceded by an
  odd number of backslashes.
- Offline QA Eval's conflict fixture now returns structured conflict views while
  preserving the existing explicit `StateGraph` workflow.

Fourth-round TDD evidence:

- RED: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m pytest tests/test_evidence_policy.py tests/test_agent_nodes.py tests/test_llm_provider.py -q`
  failed with 6 targeted failures before implementation: provider did not
  receive conflict views, table parser mishandled even backslashes, conflict
  enforcement still followed question text, and Prompt expectations were not
  aligned with structured conflict semantics.
- Focused GREEN: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m pytest tests/test_agent_graph.py tests/test_qa_eval.py tests/test_evidence_policy.py tests/test_agent_nodes.py tests/test_llm_provider.py -q`
  completed with `167 passed`.
- AI full-suite GREEN: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m pytest -q`
  completed with `229 passed, 1 skipped`; the same two existing third-party
  deprecation warnings remain.

Structured-conflict review fix:

- RED after review: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m pytest tests/test_evidence_policy.py tests/test_agent_nodes.py tests/test_llm_provider.py -q`
  failed with 3 targeted failures: judge Prompt did not request
  `conflict_views`, repeated-paper conflict views were accepted, and ordinary
  conflict sections could not cite same-paper supporting context.
- Updated `JUDGMENT_SYSTEM_PROMPT` to define `conflict_views`, empty-list
  semantics, two-or-more conflict groups, per-paper grouping, and the rule not
  to mark conflict merely because the question says conflict.
- Rejected more than one conflict view for the same paper.
- Kept exact conflict chunk coverage for `evidence_only`, but allowed ordinary
  conflict viewpoint sections to cite extra supported chunks from the same
  expected conflict paper.
- Focused GREEN: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m pytest tests/test_evidence_policy.py tests/test_agent_nodes.py tests/test_llm_provider.py -q`
  completed with `132 passed`.
- Extended focused GREEN: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m pytest tests/test_agent_graph.py tests/test_qa_eval.py tests/test_evidence_policy.py tests/test_agent_nodes.py tests/test_llm_provider.py -q`
  completed with `170 passed`.
- AI full-suite GREEN: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m pytest -q`
  completed with `232 passed, 1 skipped`; the same two existing third-party
  deprecation warnings remain.

Structured-conflict re-review fix:

- RED: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m pytest tests/test_llm_provider.py::test_judgment_prompt_requests_structured_conflict_views -q`
  failed because the judge Prompt allowed two-or-more conflict views only for
  conflicting claims, not meaningfully different paper-level views.
- Updated the judge Prompt to request conflict views for "conflicting or
  meaningfully different paper-level views/claims".
- Single-test GREEN: `1 passed`.
- Focused GREEN: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m pytest tests/test_evidence_policy.py tests/test_agent_nodes.py tests/test_llm_provider.py -q`
  completed with `132 passed`.
- Extended focused GREEN: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m pytest tests/test_agent_graph.py tests/test_qa_eval.py tests/test_evidence_policy.py tests/test_agent_nodes.py tests/test_llm_provider.py -q`
  completed with `170 passed`.
- AI full-suite GREEN: `PYTHONIOENCODING=utf-8 conda run -n paperx-ai python -m pytest -q`
  completed with `232 passed, 1 skipped`; the same two existing third-party
  deprecation warnings remain.
