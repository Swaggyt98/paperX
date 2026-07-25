# 引用溯源与 PDF 高亮实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 实现 PDF 在线预览与引用高亮：论文详情页使用 react-pdf 渲染 PDF，点击 QA 回答中的引用自动跳转到对应页码并高亮段落 bbox。

**Architecture:** 本次只改前端，不碰后端。核心是引入 `react-pdf` 替换 blob+iframe 方案，然后在 PDF Canvas 上层叠加高亮矩形层。引用跳转链路已半通（`CitationCard` 已有 Link），只需让论文详情页消费 URL 参数。

**Tech Stack:** Next.js 15, React 19, TypeScript, react-pdf, pdfjs-dist, Vitest, Testing Library.

## Global Constraints

- 设计依据固定为 `docs/superpowers/specs/2026-07-25-citation-pdf-highlight-design.md`。
- 前端代码必须放在 `main/frontend/src/` 下。
- 不修改后端代码或数据库结构。
- 不修改 `qa_citations.bbox_json` 格式。
- 新增依赖 `react-pdf`（MIT license）。
- 保持现有视觉系统（Paper/Surface/Signal/Ink 色板，8px 圆角等）。

---

## 实施步骤

- [ ] Task 1: 安装 react-pdf 依赖并配置 pdfjs worker
- [ ] Task 2: 新建 PdfViewer 组件（react-pdf 渲染，支持翻页）
- [ ] Task 3: 新建 PdfHighlightLayer 组件（bbox 坐标映射 + 矩形叠加）
- [ ] Task 4: 改造 PdfPreviewPanel，对接 PdfViewer + PdfHighlightLayer
- [ ] Task 5: 改造论文详情页，读取 URL 的 page/citationId 参数
- [ ] Task 6: 改造 PaperReaderLayout，传递 citationBbox
- [ ] Task 7: 编写单元测试（PdfViewer, PdfHighlightLayer, bbox 坐标换算）
- [ ] Task 8: 端到端验证（CITE-E2E-001, CITE-E2E-002）

---

## Task 1: 安装 react-pdf 依赖并配置 pdfjs worker

**File:** `main/frontend/package.json`

- 安装 `react-pdf` 和 `pdfjs-dist`。
- 配置 Next.js 复制 pdfjs worker 文件到 public 目录（或使用 CDN worker URL）。
- 设置 `pdfjs.GlobalWorkerOptions.workerSrc`。

**Verification:** `npx tsc --noEmit` 通过，可以 import `react-pdf` 无类型错误。

---

## Task 2: 新建 PdfViewer 组件

**File:** `main/frontend/src/components/paper/PdfViewer.tsx`

Props:
```typescript
type PdfViewerProps = {
  paperId: Id;
  targetPageNo?: number | null;
  onPageRender?: (pageNumber: number, canvasWidth: number, canvasHeight: number, viewport: number[]) => void;
};
```

功能：
- 使用 `<Document file={...}>` + `<Page pageNumber={currentPage}>` 渲染。
- `file` 参数使用对象 `{ url: "/api/v1/papers/{paperId}/file", httpHeaders: { Authorization: "Bearer ..." } }` 注入 auth token。
- `targetPageNo` 变化时调用 `setCurrentPage(targetPageNo)` 自动翻页。
- `onPageRender` 回调在 react-pdf 的 `onRenderSuccess` 触发，传出 canvas 实际尺寸和 PDF viewport 尺寸，供高亮层计算坐标。
- 显示页码指示器和简易翻页按钮（上一页/下一页）。
- 加载态和错误态：加载中显示 Skeleton，失败显示错误码。

**Verification:** 独立 story/test：传入 mock paperId，页面渲染 PDF 内容，翻页按钮可用。

---

## Task 3: 新建 PdfHighlightLayer 组件

**File:** `main/frontend/src/components/paper/PdfHighlightLayer.tsx`

Props:
```typescript
type PdfHighlightLayerProps = {
  pageNumber: number;
  bboxes: Array<{ pageNo: number; bbox: number[] }>;
  canvasWidth: number;
  canvasHeight: number;
  viewport: number[]; // [x, y, width, height] in PDF points
};
```

功能：
- 只渲染 `bboxes` 中 `pageNo === pageNumber` 的项。
- 坐标转换：PDF pt → 屏幕 px（含 Y 轴翻转，见设计文档公式）。
- 渲染绝对定位的半透明矩形（`rgba(47, 111, 115, 0.2)` 即 Signal 色低透明度，边框 `#2F6F73`）。
- 当 `bboxes` 为空数组时不渲染任何 DOM。

**Verification:** 单元测试：给定 mock bbox、canvas 尺寸和 viewport，验证矩形 `left/top/width/height` 计算正确。跨页测试：page=3 的 bbox 不在 page=2 渲染。

---

## Task 4: 改造 PdfPreviewPanel

**File:** `main/frontend/src/components/paper/PdfPreviewPanel.tsx`

改动：
- 移除 `getPaperFileBlob` 调用和 blob URL 状态。
- 移除 `<iframe>` 渲染。
- 新增 props: `citationBbox?: { pageNo: number; bbox: number[] } | null`。
- 内部状态：`canvasWidth`, `canvasHeight`, `viewport`（由 `PdfViewer.onPageRender` 回调更新）。
- 渲染结构：

```tsx
<section className="pdf-preview-panel">
  <PdfViewer paperId={paperId} targetPageNo={targetPageNo} onPageRender={...} />
  <PdfHighlightLayer
    pageNumber={targetPageNo ?? 1}
    bboxes={citationBbox ? [citationBbox] : []}
    canvasWidth={canvasWidth}
    canvasHeight={canvasHeight}
    viewport={viewport}
  />
</section>
```

**Verification:** 论文详情页 PDF 正常渲染（无 citation 场景），加载态和错误态与原先一致。

---

## Task 5: 改造论文详情页

**File:** `main/frontend/src/app/papers/[id]/page.tsx`

改动：
- 从 `useSearchParams()` 读取 `page` 和 `citationId` 参数（Next.js App Router，需 `Suspense` 包裹）。
- 新增 `citationBbox` 状态，当 `citationId` 存在时调用 `apiClient.getCitation(citationId)` 获取 `bbox` 数据。
- 将 `targetPageNo`（从 URL `page` 参数解析）和 `citationBbox` 传给 `PaperReaderLayout`。
- 移除硬编码的 `targetPageNo={null}`。

**Verification:** URL 带 `?page=3` 访问论文详情，`targetPageNo` 正确传递为 3。

---

## Task 6: 改造 PaperReaderLayout

**File:** `main/frontend/src/components/paper/PaperReaderLayout.tsx`

改动：
- Props 新增 `citationBbox?: { pageNo: number; bbox: number[] } | null`。
- 透传给 `PdfPreviewPanel`。
- 「已定位到第 N 页引用位置」提示保持现有逻辑，有 `targetPageNo` 时展示。

**Verification:** Props 类型检查通过，UI 不变。

---

## Task 7: 编写单元测试

**File:** `main/frontend/src/tests/`（或组件旁 `__tests__/`）

测试覆盖：
- `PdfViewer`: mock `react-pdf`，验证 `targetPageNo` 变化触发翻页，auth header 注入正确。
- `PdfHighlightLayer`: 验证 bbox 坐标换算公式（给定 viewport=[0, 0, 612, 792], canvas=1224x1584, bbox=[100, 200, 300, 400]，期望像素位置符合公式）。
- `PdfHighlightLayer`: 跨页过滤——`bboxes=[{pageNo:3, bbox:[...]}]`, `pageNumber=2` → 不渲染。
- 论文详情页：mock `getCitation` 返回 `bbox: [100, 200, 300, 400]`，验证 `citationBbox` 传给 `PaperReaderLayout`。

**Verification:** `npx vitest run` 全部通过。

---

## Task 8: 端到端验证

人工验收（需启动全部服务）：
1. 上传并解析一篇多页 PDF。
2. 在 QA 问答中提问，等待回答包含引用。
3. 点击引用卡片「查看论文位置」。
4. 确认：PDF 打开在对应页，该页上有半透明高亮矩形覆盖引用段落。
5. 翻到其他页：确认高亮消失。
6. 翻回目标页：确认高亮重新出现。

对齐 TDD：
- CITE-E2E-001 ✅
- CITE-E2E-002 ✅

---

## File Structure

### New

- `main/frontend/src/components/paper/PdfViewer.tsx`
- `main/frontend/src/components/paper/PdfHighlightLayer.tsx`
- `main/frontend/src/tests/PdfViewer.test.tsx`
- `main/frontend/src/tests/PdfHighlightLayer.test.tsx`

### Modify

- `main/frontend/src/components/paper/PdfPreviewPanel.tsx`
- `main/frontend/src/components/paper/PaperReaderLayout.tsx`
- `main/frontend/src/app/papers/[id]/page.tsx`
- `main/frontend/package.json`（新增依赖）
- `main/frontend/src/lib/api.ts`（可选：新增 `getCitation` 如缺失）

---

## Rollback Plan

如 `react-pdf` 集成出现问题（例如 auth header 注入不生效、worker 加载失败），回退方案：

1. 保留 `PdfViewer` 组件但底层切换为 blob+iframe 方案（恢复原有 `getPaperFileBlob` 逻辑）。
2. bbox 高亮暂时降级为「仅翻页 + 显示定位提示」，矩形叠加层留空。
3. 待 react-pdf auth 问题解决后再启用 Canvas 高亮。
