# Knowledge Base Detail Actions Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Remove duplicate knowledge-base navigation from the detail workspace and keep only truthful single-paper quick actions in the right sidebar.

**Architecture:** Keep the change inside the existing knowledge-base detail page. Update its static tab configuration and right-sidebar controls; use the existing paper reader route for the only enabled action and disabled native buttons for unimplemented capabilities.

**Tech Stack:** Next.js App Router, React 19, TypeScript, Tailwind CSS v4, Playwright.

## Global Constraints

- Do not add APIs, routes, dependencies, backend logic, or AI-service logic.
- Keep “查看关系图” and “用这个知识库提问” in the page header.
- “PDF 翻译” and “AI 精读” must be visibly disabled and marked “即将上线”.
- Preserve existing upload, paper management, polling, and statistics behavior.

---

### Task 1: Narrow tabs and paper quick actions

**Files:**
- Modify: `main/frontend/src/tests/e2e/knowledge-base-workbench.spec.ts`
- Modify: `main/frontend/src/app/knowledge-bases/[id]/page.tsx`

**Interfaces:**
- Consumes: `activePaper: Paper | null`, `router.push(path: string)`.
- Produces: tabs `论文` and `统计`; enabled link behavior `/papers/{paperId}`; disabled `PDF 翻译 · 即将上线` and `AI 精读 · 即将上线` controls.

- [ ] **Step 1: Write the failing E2E assertions**

Add assertions to `FE-E2E-003`:

```ts
await expect(page.getByRole("button", { name: "论文", exact: true })).toBeVisible();
await expect(page.getByRole("button", { name: "统计", exact: true })).toBeVisible();
await expect(page.getByRole("button", { name: "问答", exact: true })).toHaveCount(0);
await expect(page.getByRole("button", { name: "图谱", exact: true })).toHaveCount(0);
await expect(page.getByRole("button", { name: "PDF 在线预览" })).toBeVisible();
await expect(page.getByRole("button", { name: /PDF 翻译.*即将上线/ })).toBeDisabled();
await expect(page.getByRole("button", { name: /AI 精读.*即将上线/ })).toBeDisabled();
await expect(page.getByRole("button", { name: "用此知识库提问" })).toHaveCount(0);
```

- [ ] **Step 2: Run the focused test and verify RED**

Run:

```powershell
npx playwright test src/tests/e2e/knowledge-base-workbench.spec.ts -g "FE-E2E-003"
```

Expected: FAIL because the old `问答`/`图谱` tabs and knowledge-base sidebar actions still exist and the new paper actions do not.

- [ ] **Step 3: Implement the minimal page change**

Change the tab type and configuration to:

```ts
type Tab = "papers" | "stats";
const TABS = [
  { id: "papers", label: "论文" },
  { id: "stats", label: "统计" },
] satisfies { id: Tab; label: string }[];
```

Replace the right-sidebar quick actions with:

```tsx
{activePaper ? (
  <>
    <button onClick={() => router.push(`/papers/${activePaper.id}`)}>PDF 在线预览</button>
    <button type="button" disabled>PDF 翻译 <span>即将上线</span></button>
    <button type="button" disabled>AI 精读 <span>即将上线</span></button>
  </>
) : null}
```

Keep the existing visual classes and remove the obsolete knowledge-base action buttons from the sidebar.

- [ ] **Step 4: Verify GREEN and regression coverage**

Run:

```powershell
npx playwright test src/tests/e2e/knowledge-base-workbench.spec.ts
npx vitest run
npx tsc --noEmit
```

Expected: Playwright workbench tests pass, Vitest reports 77 passing tests, and TypeScript exits 0.

- [ ] **Step 5: Browser-check the annotated page and commit**

Open `/knowledge-bases/3026` at 1440×900 and confirm the two annotated regions match the approved design. Then commit only the plan, test, page, and progress record.

