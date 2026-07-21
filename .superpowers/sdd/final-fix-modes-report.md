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
