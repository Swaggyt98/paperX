# Task 6 Report: Frontend QA Workspace

Date: 2026-07-21

## Status

Implemented the personal knowledge-base QA workspace with synchronous question submission, seven answer modes, session history, Answered/Refused/Failed restoration, safe Markdown plus GFM tables, evidence badges, citation expansion/detail loading, and navigation to the existing parsed paragraph.

## Two-pass design plan

### Pass 1

- Color: reuse PaperX `paper #F7F6F2`, `ink #1F2933`, `annotation #1F6F5B`, `line #D8D4C8`, with existing processing/failure colors for refusal/failure.
- Type: reuse the application body stack (Arial / Microsoft YaHei); use the existing compact eyebrow style and monospace only for citation labels.
- Layout: a 240px session rail plus a flexible message/composer column, collapsing below 820px.
- Signature: citation cards attached to answers as research annotations.

```text
┌─ history (240) ─┬─ evidence-grounded message stream ───────────┐
│ new session     │ answer + evidence level                     │
│ recent sessions │ C1 / C2 citation details                    │
│                 │ question + mode + send                      │
└─────────────────┴──────────────────────────────────────────────┘
```

### Critique and revised plan

The first pass still risked becoming a generic chat page with nested cards. The revision removed decorative card stacking and made the memorable element functional: an **evidence margin rail**. The answer's annotation-green left rule continues into C1/C2 markers, quote expansion, and the paragraph-location link. Refusal and failure reuse this rail with amber/red instead of adding new decorative language. No unrelated shell, typography, or global design-system redesign was introduced.

## Files

- Contracts/client: `main/frontend/src/types/index.ts`, `main/frontend/src/lib/api.ts`.
- Route/orchestration: `main/frontend/src/app/knowledge-bases/[id]/qa/page.tsx`, `main/frontend/src/components/qa/QaWorkspace.tsx`, session/mode/message/answer/evidence components.
- Traceability: citation list/card plus `main/frontend/src/app/papers/[id]/page.tsx` paragraph focus.
- Entry/styles: knowledge-base workbench, `AskEntryPanel`, and focused additions in `globals.css`.
- Tests/tooling: API, jsdom component, Playwright tests, Vitest automatic JSX config, Markdown/jsdom package lock.
- Progress: `AGENTS.md`.

## TDD evidence

### RED

- `npx vitest run src/tests/api.test.ts --reporter=verbose`: 2 failed / 8 passed because `createQaSession` and `getQaSession` did not exist.
- `npx vitest run src/tests/qa-components.test.tsx --reporter=verbose`: failed because jsdom/components were absent.
- `npm run test:e2e -- qa.spec.ts knowledge-base-workbench.spec.ts` (120s bound): the new three QA flows and workbench link failed while five existing paper flows passed.
- Paragraph navigation focused RED: the new locator test failed before target class/focus behavior existed.
- Review regression RED: 1 failed / 4 passed proved a send error code was cleared by the subsequent history reload.

### GREEN

- `npx vitest run src/tests/api.test.ts src/tests/qa-components.test.tsx --reporter=verbose`: initially 14/14 passed.
- After review regression: `npx vitest run src/tests/qa-components.test.tsx --reporter=verbose`: 5/5 passed.
- Selected Playwright run completed 10/10 assertions (six workbench and four QA/navigation tests). The command wrapper later timed out while Playwright's owned Next dev server was shutting down; no test failed.
- A second explicitly managed-server attempt was bounded and failed before tests because Windows could not start the background dev server (`Start-Process` `Path`/`PATH` collision; PowerShell job did not open port 3100). It did not invalidate the earlier completed 10/10 assertion run.

### Full verification

- `npx vitest run`: 4 files / 22 tests passed (fresh final run recorded before commit).
- `npm run build`: Next.js production build passed and emitted `/knowledge-bases/[id]/qa`.
- `git diff --check`: passed.

## Visual, responsive, accessibility, and security review

A separate screenshot pass was not practical because the Playwright-owned Windows dev server did not terminate cleanly after its successful assertions; review therefore used the rendered Playwright flows plus code/layout inspection.

- Desktop keeps the required 240px rail; under 820px the rail stacks above messages, controls become vertical, and Markdown tables scroll horizontally.
- All controls use native buttons, labels and selects; active sessions expose `aria-current`; send/load states expose disabled and `aria-busy`; errors use `role=alert`; citation expansion uses `aria-expanded`.
- Keyboard focus is visible; retry restores and focuses the previous question; paragraph navigation focuses the selected parsed paragraph.
- No animation was added; reduced-motion disables smooth scroll behavior.
- `react-markdown` uses only `remark-gfm`; raw HTML rendering is not enabled.
- Citation detail is fetched only on explicit request and authorization errors remain visible by stable code.

## Contract and scope self-review

- Backend camelCase DTO fields and enum casing match the current Java records; all seven lower-case `answerMode` values are forwarded unchanged.
- An empty knowledge base does not create a session on page load. Creation occurs only through explicit new-session submit or first question submit.
- Successful/refused/failed history is reloaded from the persisted session; refusal is not rendered as a system failure.
- Sending disables question, mode and submit; failure never auto-resends and keeps a retry-to-editor action.
- Citation links use `/papers/{paperId}?page={pageNo}&paragraphId={paragraphId}` and the existing paper page focuses that paragraph; PDF canvas/bbox highlighting remains out of scope.
- No streaming, fallback knowledge base, new state library, PDF viewer, or unrelated redesign was added.

## Concerns

- The human review explicitly accepted jsdom `^26.1.0`: jsdom 29 requires Node `^22.13.0`, while this workspace runs Node `22.11.0`. `SETUP.md` now records the Markdown/GFM/jsdom dependencies and this compatibility decision.
- `npm install` reports seven dependency audit findings (five moderate, one high, one critical). No force upgrade was applied because that would exceed Task 6 and may introduce breaking changes.
- On Windows, the Playwright-owned Next dev server still prevents the command wrapper from exiting after all assertions finish. The final bounded run completed all 10/10 assertions before the 180-second wrapper timeout, and port 3100 had no listener afterward.

## Human review fixes

- Made citation `bbox` nullable end to end and render a stable `暂无 bbox` fallback.
- Made selection atomic by clearing stale messages before a new session load, and added request/operation generations so obsolete loads cannot overwrite data or release the current interaction lock.
- Applied one synchronous busy guard to first-session creation, manual creation, sending, and session switching; duplicate same-tick submits are rejected and a failed manual create preserves its title.
- Aligned persisted answered-history fixtures with the backend `SUCCEEDED` status.
- Reworked citation navigation E2E to start from the rendered citation card, load the Citation API, expand the quote, follow the generated link, and verify paragraph focus.
- Added safe-Markdown coverage proving GFM tables render while raw HTML is not mounted as an element.
- Scoped the narrow-screen workspace padding rule to the QA layout and made repeated evidence-list React keys collision-safe.

### Review RED/GREEN evidence

- Initial review regression run: 5 failed / 5 passed with one uncaught render error (nullable bbox, stale messages, duplicate first-session submit, incomplete busy lock, and lost manual title).
- Cross-workspace operation-generation regression: 1 failed / 11 skipped before the tokenized lock; it proved an obsolete selected-session request could release the newer workspace lock.
- Stale-create regression: 1 failed / 12 skipped before the operation-generation check; it proved a completed create for the previous knowledge base could enter the new workspace.
- Focused final run: `npx vitest run src/tests/api.test.ts src/tests/qa-components.test.tsx --reporter=verbose` — 2 files / 23 tests passed.
- Full final run: `npx vitest run` — 4 files / 30 tests passed.
- Production build: `npm run build` passed and emitted `/knowledge-bases/[id]/qa`.
- Selected Playwright run: 10/10 assertions passed (six workbench plus four QA/citation-navigation scenarios); only the owned-server wrapper teardown exceeded the 180-second bound.
- `git diff --check` passed.

### Final review race fixes

- Added two focused regressions for obsolete asynchronous failures: a rejected manual create after switching knowledge bases, and a send failure whose history reload overlaps a knowledge-base switch.
- RED: `npx vitest run src/tests/qa-components.test.tsx -t "does not show" --reporter=verbose` — 2 failed / 13 skipped; the old errors appeared in the newer workspace.
- GREEN: the same focused race command passed 2/2, with 13 skipped.
- Added an operation-generation check immediately before each deferred error write; no new state or abstraction was introduced.
- Narrowed persisted `QaMessageStatus` to `SUCCEEDED | REFUSED | FAILED`; `ANSWERED` remains limited to the synchronous answer API contract.
- Focused final run: `npx vitest run src/tests/api.test.ts src/tests/qa-components.test.tsx --reporter=verbose` — 2 files / 25 tests passed.
- Full final run: `npx vitest run` — 4 files / 32 tests passed.
- Production build: `npm run build` passed and emitted `/knowledge-bases/[id]/qa`.
- E2E was not rerun because no E2E behavior or fixture changed in this final review pass.
