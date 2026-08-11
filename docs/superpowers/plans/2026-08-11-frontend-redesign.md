# PaperX 前端换型 实施计划

> **For agentic workers:** 本计划按阶段切片，每个阶段独立可验收，可单独 MR。必读：`docs/superpowers/specs/2026-08-11-frontend-redesign-design.md`。
>
> 参考截图：`E:\paperX\docs\superpowers\research\`。
>
> 全程不修改任何后端 / AI 服务 / 数据库迁移 / API 契约。

**Goal:** 按设计文档把 PaperX 前端从"工程调试风格"换型为"ChatPDF + Obsidian + Elicit + Connected Papers"四风格混合的科研助手产品观感。

**Tech Stack:** Next.js 15 + React 19 + TypeScript + Tailwind CSS v4 + reactflow ^11 + react-markdown + 极少量自建组件。

## Global Constraints

- 严格沿用 TDD 已有的测试编号（`AUTH-E2E-001` `FE-E2E-001..007` `QA-E2E-001/005/006` `CITE-E2E-001/002` `GRAPH-E2E-001` `ADMIN-E2E-001/002` `FE-UNIT-001/002` `PAPER-E2E-001`）。
- 所有新增前端代码必须放在 `main/frontend/src/` 下，严格按 AGENTS.md 目录约束（`app/` `components/` `lib/` `types/` `tests/`）。
- 不新增任何后端 / AI 服务 / 数据库代码。
- 复用已有实现：`/ai-chat` 入口规则（07-24 spec）、`PaperReaderLayout` + `HighlightedPdfPage`（07-27 v2 spec）、`PaperPageRenderer`（07-27 v2 spec）、`GraphNodeDetailDialog`（08-06 expansion spec）、`paper_structured_cards` 9 字段（08-06 card spec）。
- 不引入 shadcn / Material UI / Ant Design / Framer Motion / d3 等重量级库；如确实需要 d3-quadtree 做碰撞检测，在阶段 6 单独评估。
- 每个阶段完成后跑：`npx vitest run` + `npx playwright test` + 抽查 `mvn test` 基线 186 / `pytest` 基线 321 不退化。

## 提交策略

按 8 个阶段分 8 个 commit（或按子任务进一步拆分）。每个 commit 必须：
- 通过 `npx tsc --noEmit`
- 通过 `npx vitest run`（含新增测试）
- 通过 `npx playwright test`（含新增 E2E）
- 不引入新依赖的提交应单独列出

## 阶段 1：设计 token + Tailwind v4 + 基础组件库

**Files:**

- Create: `main/frontend/tailwind.config.ts`
- Create: `main/frontend/postcss.config.mjs`
- Modify: `main/frontend/package.json`（加 `tailwindcss` `@tailwindcss/postcss` `clsx`）
- Modify: `main/frontend/src/app/globals.css`（重写为 Tailwind v4 入口 + CSS 变量）
- Create: `main/frontend/src/lib/tokens.ts`（设计 token TS 版本 + `cn()` 工具）
- Create: `main/frontend/src/components/design-system/Button.tsx`
- Create: `main/frontend/src/components/design-system/Input.tsx`
- Create: `main/frontend/src/components/design-system/Card.tsx`
- Create: `main/frontend/src/components/design-system/Pill.tsx`
- Create: `main/frontend/src/components/design-system/Dialog.tsx`
- Create: `main/frontend/src/components/design-system/Toast.tsx`
- Create: `main/frontend/src/components/design-system/index.ts`
- Create: `main/frontend/src/tests/design-system/Button.test.tsx`
- Create: `main/frontend/src/tests/design-system/Input.test.tsx`
- Create: `main/frontend/src/tests/design-system/Card.test.tsx`
- Create: `main/frontend/src/tests/design-system/Pill.test.tsx`
- Modify: `main/frontend/vitest.config.mts`（如需要新增 CSS 处理）

**Step 1.1:** 安装依赖（`npm install -D tailwindcss@^4 @tailwindcss/postcss@^4 clsx@^2`）。

**Step 1.2:** 配置 Tailwind v4 + PostCSS。`postcss.config.mjs`：

```js
export default { plugins: { "@tailwindcss/postcss": {} } };
```

`src/app/globals.css`：

```css
@import "tailwindcss";

@theme {
  --color-brand: #7c3aed;
  --color-brand-hover: #6d28d9;
  --color-brand-soft: #f3eefe;
  --color-accent: #d6f5e6;
  --color-accent-deep: #003c2f;
  --color-accent-dot: #0a3d2e;
  --color-graph-node: #1f4e4a;
  --color-graph-edge: #b8d4d1;
  --color-graph-bg: #fafbfa;
  --color-success: #2f855a;
  --color-warning: #b7791f;
  --color-danger: #c53030;
  --color-info: #3182ce;
  --color-bg: #ffffff;
  --color-bg-subtle: #f8f8fa;
  --color-bg-elevated: #ffffff;
  --color-bg-dark: #0d0d0d;
  --color-border: #e5e7eb;
  --color-border-strong: #d1d5db;
  --color-text: #1f2937;
  --color-text-muted: #6b7280;
  --color-text-on-dark: #f3f4f6;
  --font-serif: 'Newsreader', 'Source Serif Pro', 'Songti SC', serif;
  --font-sans: 'Inter', '-apple-system', 'PingFang SC', 'Microsoft YaHei', sans-serif;
  --font-mono: 'JetBrains Mono', 'Menlo', monospace;
  --radius-sm: 6px;
  --radius-md: 10px;
  --radius-lg: 16px;
  --radius-pill: 9999px;
  --shadow-sm: 0 1px 2px rgba(0,0,0,0.04);
  --shadow-md: 0 4px 12px rgba(0,0,0,0.06);
  --shadow-lg: 0 12px 32px rgba(0,0,0,0.10);
  --shadow-glow: 0 0 60px rgba(124,58,237,0.20);
}
```

**Step 1.3:** 自建 5 个核心组件（Button / Input / Card / Pill / Dialog），props 简洁：
- `Button`: `variant: 'primary' | 'outline' | 'ghost' | 'danger'`, `size: 'sm' | 'md' | 'lg'`, `loading`, `disabled`
- `Input`: `error`, `prefix`, `suffix`
- `Card`: `hoverable`, `padding: 'none' | 'sm' | 'md' | 'lg'`
- `Pill`: `tone: 'brand' | 'success' | 'warning' | 'danger' | 'neutral'`
- `Dialog`: 受控 `open` + `onClose` + `title` + `children`；用原生 `<dialog>` + Tailwind 动画

**Step 1.4:** 每个组件 1 个 vitest 单测：渲染快照、props 覆盖、点击事件。

**验收：** `npx vitest run` 通过；5 个组件在 Storybook-less 环境下能正常 import。

## 阶段 2：顶栏导航 + 登录页 + 布局骨架

**Files:**

- Create: `main/frontend/src/components/layout/TopNav.tsx`
- Create: `main/frontend/src/components/layout/AppShell.tsx`
- Create: `main/frontend/src/components/layout/EmptyState.tsx`
- Modify: `main/frontend/src/app/layout.tsx`（套 `AppShell`）
- Modify: `main/frontend/src/app/login/page.tsx`（完全重写为 Elicit 风格）
- Create: `main/frontend/src/components/auth/AuthForm.tsx`（从 login 抽出表单逻辑）
- Create: `main/frontend/src/tests/login.test.tsx`（Playwright E2E 沿用 `AUTH-E2E-001`）

**Step 2.1:** 实现 `AppShell`：包含 `TopNav` + `<main>` 容器；TopNav 4 个链接（研究库 / AI 对话区 / 论文 / 后台）+ 全局搜索框（placeholder "搜索论文 / 知识库"）+ 头像菜单（设置 / 退出）。

**Step 2.2:** 实现 `EmptyState`：props `{ title, description, action }`，内部用衬线大字 + 紫色主按钮 + 浅薄荷绿背景。

**Step 2.3:** 重写 `/login`：

```tsx
<div className="min-h-screen bg-[var(--color-accent)] relative overflow-hidden">
  {/* SVG 点阵纹理 */}
  <svg className="absolute inset-0 opacity-40" ... />
  <div className="relative z-10 flex items-center justify-center min-h-screen px-4">
    <Card className="max-w-[420px] w-full">
      <h1 className="font-serif text-[48px] text-[var(--color-accent-deep)] text-center">PaperX</h1>
      <p className="font-serif text-sm text-center mb-8">AI 科研助手 · 论文管理 + 可溯源问答</p>
      <AuthForm />
    </Card>
  </div>
</div>
```

**验收：** `AUTH-E2E-001` 通过；登录页截图与 01-elicit.png 风格对比基本一致（点阵纹理 + 衬线 logo + 圆角白卡片）。

## 阶段 3：知识库列表 + 知识库详情（多面板）

**Files:**

- Modify: `main/frontend/src/app/knowledge-bases/page.tsx`（完全重写为卡片网格）
- Modify: `main/frontend/src/app/knowledge-bases/[id]/page.tsx`（改 Obsidian 多面板）
- Create: `main/frontend/src/components/layout/ThreeColumnLayout.tsx`
- Create: `main/frontend/src/components/layout/SideNav.tsx`
- Create: `main/frontend/src/components/knowledge-base/KbCard.tsx`
- Create: `main/frontend/src/components/knowledge-base/KbStats.tsx`
- Create: `main/frontend/src/components/knowledge-base/PaperRow.tsx`
- Create: `main/frontend/src/components/knowledge-base/UploadZone.tsx`（ChatPDF 双卡片风格）
- Create: `main/frontend/src/tests/knowledge-bases.spec.ts`（Playwright E2E 沿用 `FE-E2E-001/002/003` + `PAPER-E2E-001`）

**Step 3.1:** 实现 `ThreeColumnLayout`：CSS Grid `grid-cols-[240px_1fr_320px]`，<1280px 自动折叠右栏。

**Step 3.2:** KB 列表卡片网格：grid-cols-3 (>=1024px) / 2 (>=640px) / 1；空状态用 `EmptyState`（Elicit 风格）。

**Step 3.3:** KB 详情多面板：
- 顶部元信息条（高 80px）：名称 + 统计 + 主按钮"用这个知识库提问" + 次按钮"查看关系图"
- 左栏：按状态分组的论文列表（折叠菜单）+ "上传 PDF" 入口
- 主区：模式 tab（论文 / 问答 / 图谱 / 统计）+ 内容；默认 tab 是论文，渲染 `PaperRow` 列表
- 右栏：选中论文时显示元信息卡片；未选中显示知识库统计

**Step 3.4:** `UploadZone`：ChatPDF 风格左右双卡片（拖拽上传 + 选择已有文件），围绕 `var(--shadow-glow)` 紫蓝光晕。

**验收：** `FE-E2E-001/002/003` + `PAPER-E2E-001` 通过。

## 阶段 4：AI 对话区（ChatPDF 风格）

**Files:**

- Modify: `main/frontend/src/app/ai-chat/page.tsx`（沿用 07-24 spec 的入口规则；UI 完全重写）
- Modify: `main/frontend/src/app/knowledge-bases/[id]/qa/page.tsx`（跳 `/ai-chat?kbId=...`）
- Create: `main/frontend/src/components/qa/SessionList.tsx`
- Create: `main/frontend/src/components/qa/ToolMenu.tsx`（emoji + 标签列表）
- Create: `main/frontend/src/components/qa/MessageBubble.tsx`
- Create: `main/frontend/src/components/qa/CitationPanel.tsx`（右栏证据面板）
- Create: `main/frontend/src/components/qa/Composer.tsx`（输入区 + 紫蓝光晕）
- Create: `main/frontend/src/tests/ai-chat.spec.ts`（Playwright E2E 沿用 `QA-E2E-001/005/006` + `CITE-E2E-001/002`）

**Step 4.1:** 三栏布局：左 SessionList + ToolMenu / 中 Composer + MessageBubble / 右 CitationPanel。

**Step 4.2:** `Composer` 围绕 `var(--shadow-glow)`，input 圆角 12px，发送按钮紫色。

**Step 4.3:** `MessageBubble`：用户右对齐（背景 `--color-brand-soft`），AI 左对齐（白底带边框），AI 消息下方可折叠"引用"区域。

**Step 4.4:** `CitationPanel`：列出当前 AI 回答的引用（论文标题 / 页码 / 摘要片段 / 跳转按钮），点击调用 `apiClient.getCitation` 跳到 PDF 高亮。

**Step 4.5:** 保留 07-24 spec 的 `kbId` 入口规则（URL 参数 / 用户选择 / 旧 `/qa` 跳转兼容）。

**验收：** `QA-E2E-001/005/006` + `CITE-E2E-001/002` 通过。

## 阶段 5：论文详情（PDF 阅读 + AI 工具 + 结构化卡片）

**Files:**

- Modify: `main/frontend/src/app/papers/[id]/page.tsx`（应用新顶栏 + 集成结构化卡片）
- Create: `main/frontend/src/components/paper/StructuredCardPanel.tsx`（渲染 9 字段）
- Create: `main/frontend/src/components/paper/AiToolsSidebar.tsx`（沿用 07-24 spec 的工具按钮区）
- Create: `main/frontend/src/tests/papers-detail.spec.ts`（Playwright E2E 沿用 `FE-E2E-004`）

**Step 5.1:** 顶部论文元信息条（高 64px）：标题 + 作者 + 年份 + 状态 pill + 关联知识库面包屑。

**Step 5.2:** 主区双栏：左 65% PDF 阅读器（沿用 `PaperReaderLayout` + `HighlightedPdfPage` + `PaperPageRenderer` 已有实现）；右 35% `AiToolsSidebar` + `StructuredCardPanel`。

**Step 5.3:** `StructuredCardPanel`：9 字段折叠列表（研究问题 / 方法 / 实验设置 / 数据集 / 基线 / 结果 / 结论 / 局限性 / 推荐问题），每项用 Pill 标题 + 文本块；卡片化背景 `--color-bg-subtle`。

**验收：** `FE-E2E-004` 通过；引用高亮功能不受影响（`CITE-E2E-001/002` 仍绿）。

## 阶段 6：知识图谱（Connected Papers 径向布局）

**Files:**

- Modify: `main/frontend/src/components/graph/PaperGraphView.tsx`（替换默认布局）
- Create: `main/frontend/src/lib/graph-layout.ts`（径向布局算法）
- Modify: `main/frontend/src/app/knowledge-bases/[id]/graph/page.tsx`（顶部 tab + 径向图）
- Create: `main/frontend/src/tests/graph.spec.ts`（Playwright E2E 沿用 `GRAPH-E2E-001`）

**Step 6.1:** `lib/graph-layout.ts`：
- 输入：节点列表 `{ id, label, weight, degree }` + 边列表
- 输出：每个节点 `{ id, x, y, radius, color }`
- 算法：取 degree 最高的节点为圆心 (0, 0)；其余节点按 degree 降序排序，按 log 半径分层；每层用极坐标均匀分布
- 节点半径：8 + sqrt(weight) * 4（最大 40）
- 颜色：按 nodeType 分桶（沿用 08-06 expansion spec 的 5 类型颜色：PAPER 蓝 / TOPIC 紫 / METHOD 绿 / TASK 橙 / DATASET 粉）

**Step 6.2:** `PaperGraphView`：用 reactflow 但节点 `position` 来自 `lib/graph-layout.ts` 计算结果；删除自动 force layout；保留 `GraphNodeDetailDialog`。

**Step 6.3:** 节点 hover 浮窗：显示论文标题 + 摘要片段（用 reactflow `Tooltip`）。

**Step 6.4:** 顶部 tab `论文关系图` `主题聚类` `方法/任务/数据集`（沿用 08-06 expansion spec）。

**验收：** `GRAPH-E2E-001` 通过；视觉抽查与 04-connected-papers.png 风格基本一致（径向 + 节点大小映射权重 + 简洁连线）。

## 阶段 7：后台（Linear 暗色风格）

**Files:**

- Modify: `main/frontend/src/app/admin/page.tsx`（应用暗色主题）
- Create: `main/frontend/src/components/admin/AdminTable.tsx`
- Create: `main/frontend/src/components/admin/AdminTabs.tsx`
- Create: `main/frontend/src/tests/admin.spec.ts`（Playwright E2E 沿用 `ADMIN-E2E-001/002` + `FE-E2E-007`）

**Step 7.1:** 在 `AppShell` 内支持 `theme="dark"` prop，Admin 页面用 `<AppShell theme="dark">`。

**Step 7.2:** `AdminTable`：紧凑表格，行高 40px，hover 背景 `#1a1a1a`，分隔线 `#262626`。

**Step 7.3:** 顶部 tab `用户` `白名单` `用量` `失败日志` `内置库`。

**验收：** `ADMIN-E2E-001/002` + `FE-E2E-007` 通过；后台页截图与 12b-linear-features.png 风格一致（暗色紧凑）。

## 阶段 8：通用态统一 + 视觉回归

**Files:**

- Create: `main/frontend/src/components/layout/LoadingSpinner.tsx`
- Create: `main/frontend/src/components/layout/ErrorBoundary.tsx`
- Create: `main/frontend/src/components/layout/Toast.tsx`（已在阶段 1 创建，复用）
- Modify: 所有 `*.tsx` 应用统一的加载态 / 错误态 / 空状态 / Toast
- Create: `main/frontend/src/tests/__snapshots__/*.snap`（vitest 截图回归）

**Step 8.1:** Toast 系统：`ToastProvider` + `useToast()` hook；4 种 tone（success / warning / danger / info）。

**Step 8.2:** LoadingSpinner：3 种 size，圆环动画用 Tailwind `animate-spin`。

**Step 8.3:** ErrorBoundary：捕获子组件错误，显示统一错误页（衬线大字"出错了"+ 重试按钮 + 错误码）。

**Step 8.4:** 视觉回归：在 vitest 中用 `toMatchSnapshot` 给 6 个核心页面（login / KB list / KB detail / AI chat / paper detail / graph）拍快照，存入 `tests/__snapshots__/`。

**验收：** 所有现有测试编号仍绿；新增快照测试覆盖 6 个页面；视觉抽查 6 张新旧对比截图归档到 `docs/superpowers/research/`。

## File Structure 总览

### 新建

```text
main/frontend/
├── tailwind.config.ts
├── postcss.config.mjs
├── src/
│   ├── components/
│   │   ├── design-system/{Button,Input,Card,Pill,Dialog,Toast,index}.tsx
│   │   ├── layout/{TopNav,AppShell,ThreeColumnLayout,SideNav,EmptyState,LoadingSpinner,ErrorBoundary}.tsx
│   │   ├── knowledge-base/{KbCard,KbStats,PaperRow,UploadZone}.tsx
│   │   ├── qa/{SessionList,ToolMenu,MessageBubble,CitationPanel,Composer}.tsx
│   │   ├── paper/{StructuredCardPanel,AiToolsSidebar}.tsx
│   │   └── admin/{AdminTable,AdminTabs}.tsx
│   ├── lib/
│   │   ├── tokens.ts
│   │   └── graph-layout.ts
│   ├── tests/
│   │   ├── design-system/{Button,Input,Card,Pill}.test.tsx
│   │   ├── login.test.tsx
│   │   ├── knowledge-bases.spec.ts
│   │   ├── ai-chat.spec.ts
│   │   ├── papers-detail.spec.ts
│   │   ├── graph.spec.ts
│   │   ├── admin.spec.ts
│   │   └── __snapshots__/*.snap
```

### 修改

- `main/frontend/package.json`（+ tailwindcss / @tailwindcss/postcss / clsx）
- `main/frontend/src/app/globals.css`（重写）
- `main/frontend/src/app/layout.tsx`（套 AppShell）
- `main/frontend/src/app/login/page.tsx`（重写）
- `main/frontend/src/app/knowledge-bases/page.tsx`（重写）
- `main/frontend/src/app/knowledge-bases/[id]/page.tsx`（重写）
- `main/frontend/src/app/knowledge-bases/[id]/qa/page.tsx`（跳 /ai-chat）
- `main/frontend/src/app/knowledge-bases/[id]/graph/page.tsx`（加 tab + 径向图）
- `main/frontend/src/app/ai-chat/page.tsx`（重写）
- `main/frontend/src/app/papers/[id]/page.tsx`（重写）
- `main/frontend/src/app/admin/page.tsx`（暗色主题）
- `main/frontend/src/components/graph/PaperGraphView.tsx`（替换布局）
- `main/frontend/vitest.config.mts`（如需要新增 CSS 处理）

### 不变

- 所有后端代码（main/backend）
- 所有 AI 服务代码（main/ai-service）
- 所有数据库迁移
- 所有 API 契约
- 现有 7 月 8 月的 spec / plan（仅引用，不修改）

## 测试矩阵

| 测试编号 | 阶段 | 类型 | 验收 |
|---|---|---|---|
| `AUTH-E2E-001` | 2 | Playwright | 登录后跳转 /knowledge-bases |
| `FE-E2E-001` | 3 | Playwright | KB 列表只展示自己的 |
| `FE-E2E-002` | 3 | Playwright | 创建知识库出现在首页 |
| `FE-E2E-003` | 3 | Playwright | KB 详情布局正确 |
| `FE-E2E-004` | 5 | Playwright | 论文详情展示 PDF / 卡片 / 摘要 |
| `FE-E2E-005` | 4 | Playwright | 切换回答模式请求携带 mode |
| `FE-E2E-006` | 4 | Playwright | 历史问答展示 |
| `FE-E2E-007` | 7 | Playwright | 后台展示用户 / 白名单 / 用量 |
| `QA-E2E-001` | 4 | Playwright | 聊天提问展示回答 / 引用 / 证据 |
| `QA-E2E-005` | 4 | Playwright | 回答模式选择 |
| `QA-E2E-006` | 4 | Playwright | 历史问答 |
| `CITE-E2E-001` | 4 | Playwright | 点击引用跳转 PDF 高亮 |
| `CITE-E2E-002` | 4 | Playwright | 引用高亮不串页 |
| `GRAPH-E2E-001` | 6 | Playwright | 点击图谱节点展示详情 |
| `ADMIN-E2E-001` | 7 | Playwright | 后台用户列表可筛选 |
| `ADMIN-E2E-002` | 7 | Playwright | 后台白名单操作 |
| `PAPER-E2E-001` | 3 | Playwright | 上传 PDF 显示进度和状态 |
| `FE-UNIT-001` | 4 | Vitest | 引用组件渲染 |
| `FE-UNIT-002` | 3 | Vitest | 上传组件校验 |
| 5 个 design-system 组件单测 | 1 | Vitest | 渲染 / props / 事件 |
| 6 个核心页面快照测试 | 8 | Vitest | `toMatchSnapshot` |

## 风险与回退

| 风险 | 缓解 | 回退方案 |
|---|---|---|
| Tailwind v4 与 Next.js 15 兼容性 | 阶段 1 先做最小 demo 验证；如失败切 v3 | 改用 CSS Modules + tokens.ts |
| 径向布局算法在节点 >100 时性能差 | 阶段 6 评估；如差引入 d3-quadtree 碰撞检测 | 退化为 d3-force；最差退回 react-flow 默认布局 |
| 整体换型期间功能回归 | 每阶段跑 mvn test / pytest / vitest / playwright 全套基线 | 按阶段回滚 commit |
| 图谱节点过密导致视觉混乱 | 阶段 6 加 zoom limit (0.5x~2x) + fitView；>200 节点时显示聚类预览 | 仅展示前 50 节点 + "展开全部"按钮 |

## 完成定义

1. 8 个阶段全部完成，每阶段 commit + 测试 + 视觉抽查通过
2. Backend `mvn test` 186 全绿不退化
3. Frontend `vitest run` 51+ + 新增 20+ 测试全绿
4. AI `pytest` 321 全绿不退化
5. Playwright `FE-E2E-*` / `QA-E2E-*` / `CITE-E2E-*` / `GRAPH-E2E-*` / `ADMIN-E2E-*` / `AUTH-E2E-001` / `PAPER-E2E-001` 全绿
6. 6 张新旧对比截图归档到 `docs/superpowers/research/compare/`
7. 开发进度表更新本功能为"已完成（视觉换型）"，附 commit hash 列表
