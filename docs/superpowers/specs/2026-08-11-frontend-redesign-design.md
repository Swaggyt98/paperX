# PaperX 前端换型设计（ChatPDF + Obsidian + Elicit + Connected Papers）

日期：2026-08-11
作者：Codex + 讨哥
依据：讨哥 2026-08-11 选定主风格

## 1. 背景

PaperX 已有完整后端、PDF 解析、RAG 索引、QA/Agent、引用、高亮、知识图谱和物理删除链。前端 MVP 完成于 2026-07-18（论文管理 + 上传 + 解析 + 列表），2026-07-24 增加了阅读 + AI 工作区改造，但仍偏"工程调试工作台"风格，缺乏一致的设计语言和品牌感。

2026-08-11 讨哥决定对前端做一次**整体换型**，采用如下风格的混合：

| 主风格 | 来源 | 用途 |
|---|---|---|
| **ChatPDF** | 07-chatpdf.png | 全站工作界面骨架：左侧栏 + 中间聚焦卡片 + 顶部模式 tab |
| **Obsidian** | 22-obsidian.png | 多面板工作区：侧栏 + 主区 + 右侧详情；紫色品牌色；深色备选 |
| **Elicit** | 01-elicit.png | 营销/空状态气质：衬线大标题 + 浅薄荷绿点阵 + 圆角搜索框 |
| **Connected Papers** | 04-connected-papers.png | 图谱页：径向布局 + 深青绿节点 + 半透明连线 |

本 spec 是 `2026-07-18-frontend-mvp-workbench-design.md` 和 `2026-07-24-frontend-reading-ai-workspace-design.md` 的**整体视觉升级**，不修改任何后端 API 契约或数据模型。

参考截图存放：`E:\paperX\docs\superpowers\research\`。

## 2. 目标

1. 建立一套统一的视觉设计系统（色板、字体、间距、圆角、阴影、组件 token），后续所有页面必须遵循。
2. 在保留 MVP 全部功能、TDD 测试编号、API 契约的前提下，全站刷新观感。
3. 登录页 + 营销/空状态页面采用 **Elicit 学术气质**（衬线 + 浅薄荷绿 + 点阵纹理）。
4. AI 对话区 + 论文详情页采用 **ChatPDF 工作流**（左栏工具/历史 + 主区聚焦卡片 + 顶部模式 tab）。
5. 知识库详情页采用 **Obsidian 多面板**（左栏文件树 + 中间内容 + 右侧详情/图谱预览）。
6. 知识图谱页采用 **Connected Papers 风格**（径向布局 + 深青绿节点）。
7. 后台管理采用 **Linear 风格**（暗色紧凑列表 + 极少装饰）。

## 3. 非目标

- 不修改任何后端 API、AI 服务、数据结构、数据库迁移。
- 不实现新功能（如论文翻译、论文精读、生成综述、提取实验表格）——保留 07-24 spec 的占位入口。
- 不引入新的构建系统或 SSR 方案（继续 Next.js 15 App Router）。
- 不引入重量级 UI 框架（不使用 Material UI / Ant Design）。如需组件，使用 **Tailwind CSS v4 + 极少量自建组件**。
- 不营销首页改版 —— 登录后的首屏仍然是工作台。
- 不实现明暗主题切换（首版只支持浅色 + 暗色可选后台页）。

## 4. 设计系统

### 4.1 色板（CSS 变量名 → 实际值）

```text
品牌主色（Obsidian 紫）：
  --color-brand        #7c3aed   实心 CTA / 链接 / 选中态
  --color-brand-hover  #6d28d9   实心 CTA hover
  --color-brand-soft   #f3eefe   浅紫背景（高亮胶囊 / hover 行）

学术气质色（Elicit 薄荷绿）：
  --color-accent       #d6f5e6   浅薄荷绿背景（登录页 / 空状态）
  --color-accent-deep  #003c2f   深绿文字 / 标题
  --color-accent-dot   #0a3d2e   点阵纹理

图谱色（Connected Papers 深青绿）：
  --color-graph-node   #1f4e4a   图谱节点填充
  --color-graph-edge   #b8d4d1   图谱连线
  --color-graph-bg     #fafbfa   图谱背景

状态色：
  --color-success      #2f855a   解析成功
  --color-warning      #b7791f   解析中
  --color-danger       #c53030   解析失败 / 错误
  --color-info         #3182ce   信息提示

中性色（ChatPDF 中性白 + Obsidian 暗黑备选）：
  --color-bg           #ffffff   主背景
  --color-bg-subtle    #f8f8fa   卡片/侧栏背景
  --color-bg-elevated  #ffffff   弹窗 / 浮层（带阴影）
  --color-bg-dark      #0d0d0d   后台页面背景（Linear 风格）
  --color-border       #e5e7eb   分隔线
  --color-border-strong#d1d5db   输入框边框
  --color-text         #1f2937   主文字
  --color-text-muted   #6b7280   次要文字 / placeholder
  --color-text-on-dark #f3f4f6   暗黑模式下的文字
```

### 4.2 字体

```text
衬线（Elicit 学术气质，用于品牌标题 / 营销 / 大标题）：
  --font-serif: 'Newsreader', 'Source Serif Pro', 'Songti SC', serif

无衬线（主字体，所有正文 / 组件）：
  --font-sans: 'Inter', '-apple-system', 'PingFang SC', 'Microsoft YaHei', sans-serif

等宽（用于代码 / DOI / chunk id）：
  --font-mono: 'JetBrains Mono', 'Menlo', monospace
```

字号阶梯：

```text
--text-xs    12px   label / 标签
--text-sm    14px   正文 / 表格
--text-base  16px   主正文
--text-lg    18px   小标题
--text-xl    24px   卡片标题
--text-2xl   32px   页面标题
--text-3xl   48px   登录页 / 营销 hero
--text-4xl   72px   极大装饰
```

### 4.3 间距、圆角、阴影

```text
--space-1   4px
--space-2   8px
--space-3   12px
--space-4   16px
--space-5   24px
--space-6   32px
--space-7   48px
--space-8   64px

--radius-sm  6px     输入框 / 小按钮
--radius-md  10px    卡片 / 按钮
--radius-lg  16px    大卡片 / 弹窗
--radius-pill 9999px 胶囊 / 标签

--shadow-sm  0 1px 2px rgba(0,0,0,0.04)
--shadow-md  0 4px 12px rgba(0,0,0,0.06)
--shadow-lg  0 12px 32px rgba(0,0,0,0.10)   用于浮层 / 弹窗
--shadow-glow 0 0 60px rgba(124,58,237,0.20)  ChatPDF 紫蓝光晕（QA / 上传卡）
```

### 4.4 组件 token 速查表

| 组件 | 圆角 | 边框 | 背景 | 阴影 |
|---|---|---|---|---|
| Button (primary) | --radius-md | none | --color-brand | none |
| Button (outline) | --radius-md | 1px --color-border | transparent | none |
| Button (ghost) | --radius-md | none | --color-brand-soft | none |
| Input | --radius-sm | 1px --color-border-strong | --color-bg | --shadow-sm |
| Card | --radius-lg | 1px --color-border | --color-bg-elevated | --shadow-md |
| Modal/Dialog | --radius-lg | none | --color-bg-elevated | --shadow-lg |
| Tag/Pill | --radius-pill | none | --color-brand-soft | none |
| Tooltip | --radius-sm | none | #1f2937 | --shadow-md |
| Toast | --radius-md | none | --color-bg-elevated | --shadow-lg |

## 5. 全局布局

### 5.1 顶部导航（Elicit 风格 + Obsidian 精简）

```text
┌─────────────────────────────────────────────────────────────────┐
│ PaperX    研究库  AI 对话区  论文  后台          [搜索]  头像▾  │
└─────────────────────────────────────────────────────────────────┘
```

- 顶栏高度 56px，背景 `--color-bg`，底边 1px `--color-border`
- Logo 用衬线字体 "PaperX"，品牌色 `--color-accent-deep`
- 导航链接：无衬线 14px，未选中 `--color-text`，选中下边 2px `--color-brand`
- 右侧：全局搜索框（圆角，输入 `/` 快捷键唤起），用户头像

### 5.2 工作区布局（Obsidian 多面板）

知识库详情页、AI 对话区采用：

```text
┌─ 顶栏 ─────────────────────────────────────────────────────────┐
├──────────┬─────────────────────────────┬────────────────────────┤
│ 侧栏     │ 主区                        │ 右侧详情              │
│ 240px    │ flex-1                      │ 320px (可折叠)         │
│          │                             │                        │
│ 文件树 / │  内容 / 聊天 / PDF           │ 引用 / 节点详情 /      │
│ 历史会话 │                             │ 元信息                 │
│          │                             │                        │
└──────────┴─────────────────────────────┴────────────────────────┘
```

### 5.3 单栏布局（KB 列表 / 后台 / 简单页）

```text
┌─ 顶栏 ─────────────────────────────────────────────────────────┐
├─────────────────────────────────────────────────────────────────┤
│  内容容器 max-width 1280px，居中，padding 24px                  │
└─────────────────────────────────────────────────────────────────┘
```

## 6. 各页面规范

### 6.1 `/login`（Elicit 风格）

参考 01-elicit.png。

布局：
- 满屏 `--color-accent` 浅薄荷绿背景
- 背景叠加 SVG 点阵纹理（点直径 1.5px，间距 12px，颜色 `--color-accent-dot` 半透明 0.4）
- 中央白色卡片（最大宽 420px，圆角 16px，阴影 --shadow-md）
- 卡片内：
  - 顶部衬线 logo "PaperX"，字号 48px，颜色 `--color-accent-deep`
  - 副标题衬线小字 "AI 科研助手 · 论文管理 + 可溯源问答"
  - 间距 32px
  - 用户名输入（圆角，圆角 6px，1px 边框，focus 时边框变 `--color-brand`）
  - 密码输入（同上）
  - 主按钮 "登录"，满宽，深绿 `--color-accent-deep` 实心，hover 时变 `--color-brand-hover`
  - 错误提示：底部红字 12px

TDD 对应：`AUTH-E2E-001`。

### 6.2 `/knowledge-bases`（KB 列表）

布局：
- 单栏容器
- 顶部：页面标题 "我的研究库"（衬线 32px）+ 右侧 "新建知识库" 紫色主按钮
- 副标题：当前统计 "共 X 个知识库 · 共 Y 篇论文"
- 网格布局：3 列（>=1024px）/ 2 列（>=640px）/ 1 列，gap 24px
- 卡片：
  - 圆角 16px，1px border，padding 24px
  - 顶部：知识库名称（衬线 24px，深绿）
  - 副行：研究领域（12px muted）
  - 描述（2 行截断，14px text）
  - 标签行：tag pill（薄荷绿底）
  - 底部：论文数 / 解析数 / 创建时间 + "进入 →" 链接
  - hover：上移 2px + 阴影 --shadow-md + 边框变 `--color-brand`
- 空状态（Elicit 风格）：浅薄荷绿背景 + 点阵纹理 + 居中衬线大字 "还没有研究库" + 描述 + 主按钮

TDD 对应：`FE-E2E-001`、`FE-E2E-002`、`KB-API-001`。

### 6.3 `/knowledge-bases/[id]`（知识库详情，Obsidian 多面板）

布局：
- 顶部知识库元信息条（高 80px）：名称 + 研究方向 + 标签 + 统计徽章（论文数 / 已解析数 / 图谱节点数）+ 右侧主操作 "用这个知识库提问"（紫色主按钮，跳 `/ai-chat?kbId=...`）+ 次操作 "查看关系图"（描边按钮，跳 `/knowledge-bases/[id]/graph`）
- 三栏布局（>=1280px 显示三栏；<1280px 隐藏右侧详情）：
  - 左栏 240px：知识库内文件树 / 论文列表（按状态分组的折叠菜单：解析中 / 已解析 / 失败）+ "上传 PDF" 入口
  - 主区 flex-1：
    - 顶部模式 tab（ChatPDF 风格）：`论文` `问答` `图谱` `统计`
    - 默认 tab 是 `论文`，内容为论文列表（卡片化，每行：标题 / 作者 / 年份 / 状态 pill / 操作）
    - "上传 PDF" 按钮在 tab 行右侧，弹出 ChatPDF 风格的双卡片（拖拽上传 + 选择已有文件）
  - 右栏 320px（可折叠）：选中论文时显示元信息（解析状态 / 创建时间 / 关联图谱节点）；未选中时显示知识库统计卡片
- 多文件上传（沿用 07-24 spec 实现 + 大文件 XMLHttpRequest 直连 8080）

TDD 对应：`FE-E2E-003`、`PAPER-E2E-001`、`PAPER-E2E-002`。

### 6.4 `/ai-chat`（AI 对话区，ChatPDF 风格）

布局：
- 三栏：
  - 左栏 240px：会话历史列表（带搜索框 + "新建会话" 按钮）；下方"工具"折叠菜单（与 ChatPDF 类似的 emoji + 简短标签：聊天 / 摘要 / AI 检测 / 抽卡 / 科研）
  - 主区 flex-1：
    - 顶部状态条：高 56px，显示当前选中知识库（kbId 来源：URL 参数 / 用户选择）+ 回答模式下拉（与 07-24 spec 一致）
    - 聊天区：消息气泡（左：用户 / 右：AI），气泡圆角 16px；AI 消息带"引用"折叠区域（点击展开引用卡片）
    - 底部输入区：圆角 12px 输入框，placeholder "提问这个知识库的论文..."；右侧紫色发送按钮
    - 围绕输入区有 **紫蓝渐变光晕**（`--shadow-glow` + 紫色到蓝色渐变背景），与 ChatPDF 一致
  - 右栏 320px：当前 AI 回答的"证据面板"，展示引用列表（论文标题 / 页码 / 摘要片段 / 跳转 PDF 按钮）+ 证据等级指示器

TDD 对应：`QA-E2E-001`、`QA-E2E-005`、`QA-E2E-006`、`CITE-E2E-001`、`CITE-E2E-002`、`FE-E2E-005`。

### 6.5 `/papers/[id]`（论文详情，沿用 07-24 阅读 + AI 工具）

布局：
- 顶部论文元信息条：高 64px，标题 + 作者 + 年份 + 状态 pill + 关联知识库面包屑
- 主区双栏：
  - 左 65%：PDF 阅读器（PDF.js，沿用现有 `PaperReaderLayout` + `HighlightedPdfPage` + `PaperPageRenderer`）
  - 右 35%：AI 工具按钮区（07-24 spec 已有）+ 论文结构化卡片（PaperStructuredCard 9 字段，沿用 08-06 spec 实现后的渲染）+ 引用预览

TDD 对应：`FE-E2E-004`、`CITE-E2E-001`、`CITE-E2E-002`、`FE-UNIT-001`。

### 6.6 `/knowledge-bases/[id]/graph`（知识图谱，Connected Papers 风格）

布局：
- 单栏容器（高度撑满 100vh）
- 顶部 tab：`论文关系图` `主题聚类` `方法/任务/数据集`（沿用 08-06 spec 三个图谱）
- 主区：径向布局（替换现有 react-flow 默认布局）
  - 算法：以选中节点为中心（如未选则取节点度最高的节点），其余节点按相似度权重排序到同心圆
  - 节点：圆形（直径按 degree/weight 缩放 8~40px），填充 `--color-graph-node`，边框 1px `--color-graph-edge`，选中态外圈 2px `--color-brand`
  - 边：直线或曲线，颜色 `--color-graph-edge`，粗细按 weight 缩放 1~3px
  - 背景：`--color-graph-bg`
  - 节点 hover：浮窗显示论文标题 + 摘要片段
  - 节点点击：右下角弹出节点详情 dialog（沿用 08-06 spec `GraphNodeDetailDialog`）

TDD 对应：`GRAPH-E2E-001`、`GRAPH-API-001`。

### 6.7 `/admin`（后台，Linear 风格）

布局：
- 整体切换为暗色模式（背景 `--color-bg-dark`，文字 `--color-text-on-dark`）
- 单栏容器
- 顶部：页面标题 "后台管理"（无衬线 24px，白色）+ 顶部 tab `用户` `白名单` `用量` `失败日志` `内置库`
- 内容：紧凑表格，列：标识 / 描述 / 状态 / 操作；行高 40px；hover 时背景 `#1a1a1a`；分隔线 1px `#262626`

TDD 对应：`ADMIN-E2E-001`、`ADMIN-E2E-002`、`FE-E2E-007`。

## 7. 实施策略

### 7.1 阶段划分（按依赖顺序）

| 阶段 | 内容 | 验收 |
|---|---|---|
| **阶段 1** | 设计 token + Tailwind v4 + 基础组件库 | 全局 CSS 变量生效；按钮/输入/卡片/标签 4 个组件有单元测试 |
| **阶段 2** | 顶栏导航 + 登录页 + 布局骨架 | `AUTH-E2E-001` 通过 |
| **阶段 3** | 知识库列表 + 知识库详情（多面板） | `FE-E2E-001/002/003` 通过；`PAPER-E2E-001` 通过 |
| **阶段 4** | AI 对话区（ChatPDF 风格） | `QA-E2E-001/005/006` 通过；`CITE-E2E-001/002` 通过 |
| **阶段 5** | 论文详情（PDF 阅读 + AI 工具 + 结构化卡片渲染） | `FE-E2E-004` 通过 |
| **阶段 6** | 知识图谱（Connected Papers 径向布局） | `GRAPH-E2E-001` 通过 |
| **阶段 7** | 后台（Linear 暗色风格） | `ADMIN-E2E-001/002`、`FE-E2E-007` 通过 |
| **阶段 8** | 空状态、错误页、加载态、Toast、Tooltip 等通用态统一 | `FE-UNIT-001/002` 通过；可视化回归 |

### 7.2 文件结构

新增：

```text
main/frontend/
├── tailwind.config.ts
├── postcss.config.mjs
├── src/
│   ├── app/
│   │   └── globals.css                # 重写：CSS 变量 + Tailwind 入口
│   ├── components/
│   │   ├── design-system/             # 新增：基础组件
│   │   │   ├── Button.tsx
│   │   │   ├── Input.tsx
│   │   │   ├── Card.tsx
│   │   │   ├── Pill.tsx
│   │   │   ├── Dialog.tsx
│   │   │   ├── Toast.tsx
│   │   │   └── index.ts
│   │   ├── layout/                    # 新增：布局组件
│   │   │   ├── TopNav.tsx
│   │   │   ├── AppShell.tsx           # 顶栏 + 内容容器
│   │   │   ├── ThreeColumnLayout.tsx  # 240/flex/320
│   │   │   ├── SideNav.tsx
│   │   │   └── EmptyState.tsx
│   │   ├── graph/
│   │   │   └── RadialGraphLayout.tsx  # 替换 PaperGraphView 的默认布局
│   │   └── paper/
│   │       └── StructuredCardPanel.tsx  # 渲染 9 字段卡片
│   ├── lib/
│   │   ├── tokens.ts                  # 设计 token TS 版本
│   │   └── graph-layout.ts            # 径向布局算法
│   └── tests/
│       └── design-system/             # 新增：组件单元测试
│           ├── Button.test.tsx
│           ├── Input.test.tsx
│           └── ...
```

修改：

- 所有 `src/app/**/*.tsx` 应用新的 `AppShell` + `TopNav`
- `src/app/login/page.tsx` 完全重写为 Elicit 风格
- `src/app/knowledge-bases/page.tsx` 完全重写为卡片网格
- `src/app/knowledge-bases/[id]/page.tsx` 改为多面板
- `src/app/knowledge-bases/[id]/qa/page.tsx` 改为跳 `/ai-chat?kbId=...` 或内联复用 AI Chat 组件
- `src/app/ai-chat/page.tsx` 完全重写为 ChatPDF 风格（沿用 07-24 spec 创建）
- `src/app/papers/[id]/page.tsx` 应用新顶栏 + 集成 `StructuredCardPanel`
- `src/app/knowledge-bases/[id]/graph/page.tsx` 切换 `RadialGraphLayout`
- `src/app/admin/page.tsx` 应用暗色主题

### 7.3 依赖

新增（package.json）：

```json
{
  "tailwindcss": "^4.0.0",
  "@tailwindcss/postcss": "^4.0.0",
  "clsx": "^2.1.0"
}
```

不引入：shadcn / Material UI / Ant Design / Framer Motion（保持精简）。

### 7.4 关键决策

1. **不引入 shadcn/ui**：shadcn 会引入大量组件（~30+），对当前 5 个核心组件来说太重。我们只自建 5 个核心组件（Button / Input / Card / Pill / Dialog），其余按需扩展。
2. **不引入 Framer Motion / 动画库**：Obsidian / Elicit 都是静态页面气质，过度动画反而破坏学术感。只用 Tailwind 自带的 `transition` 类。
3. **图谱径向布局自实现**：Connected Papers 的视觉是 d3-force + 手动径向分布。我们用 `reactflow` 的节点位置计算（不引入 d3），保持依赖最少。算法逻辑写在 `lib/graph-layout.ts`。
4. **不重写后端**：API 契约保持完全兼容，仅修改前端 UI 层。
5. **测试策略**：每个新组件至少 1 个 vitest 单测；每个改动页面至少 1 个 Playwright E2E（沿用已有测试编号）。视觉回归通过截图对比（vitest 的 `toMatchSnapshot`）。

## 8. 风险与回退

| 风险 | 缓解 |
|---|---|
| Tailwind v4 与 Next.js 15 兼容性 | 用官方 `@tailwindcss/postcss` 插件；如失败回退到 v3 |
| 径向布局算法在节点 >100 时性能差 | 用 d3-quadtree 做碰撞检测；如果仍卡，再考虑引入 d3-force |
| 整体换型期间功能回归 | 保持 API 契约不变；每个阶段跑一遍 `mvn test` + `vitest run` + `playwright test` 基线 |
| 图谱节点过密导致视觉混乱 | 加 zoom limit (0.5x~2x) + 自动 fitView；>200 节点时降级为聚类预览 |

## 9. 与已有 spec / plan 的关系

- 不修改：`2026-07-18-frontend-mvp-workbench-design.md`（MVP 功能定义）、`2026-07-20-rag-data-layer-design.md`、`2026-07-20-qa-agent-mvp-design.md`、`2026-07-21-openai-compatible-model-negotiation-design.md`、`2026-07-22-qa-50-question-quality-gate-design.md`、`2026-07-24-frontend-reading-ai-workspace-design.md`、`2026-07-25-citation-pdf-highlight-design.md`、`2026-07-27-citation-pdf-highlight-v2-design.md`、`2026-07-27-ai-parser-bbox-design.md`、`2026-07-27-physical-deletion-design.md`、`2026-07-27-knowledge-graph-design.md`、`2026-08-06-structured-card-design.md`、`2026-08-06-graph-expansion-design.md`。
- 复用：`2026-07-24` 的 `/ai-chat` 入口规则、`/knowledge-bases/{kbId}/qa` 兼容性跳转、`PaperReaderLayout` + `HighlightedPdfPage` + `PaperPageRenderer` 实现。
- 复用：`2026-08-06-structured-card` 的 9 字段 `paper_structured_cards` 数据。
- 复用：`2026-08-06-graph-expansion` 的 `GraphNodeDetailDialog` + 三类图谱 tab。

## 10. 验收

完成条件：

1. 8 个阶段全部完成
2. Backend `mvn test` 现有基线 186+ 全绿
3. Frontend `vitest run` 现有基线 51+ + 新增组件/页面测试全绿
4. AI `pytest` 现有基线 321 全绿
5. 真实 PDF 上传 → 解析 → 问答 → 引用 → 高亮 → 图谱 8 步链路 E2E 通过
6. 视觉抽查：登录页 / KB 列表 / KB 详情 / AI 对话 / 论文详情 / 图谱 6 张页面与 `docs/superpowers/research/` 参考风格一致
7. 开发进度表更新本功能为"已完成（视觉换型）"，并附 4-6 张新旧对比截图
