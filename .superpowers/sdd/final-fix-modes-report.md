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
