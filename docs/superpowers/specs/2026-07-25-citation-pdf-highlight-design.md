# PaperX 引用溯源与 PDF 高亮设计

> 已被 `docs/superpowers/specs/2026-08-13-dynamic-pdf-citation-highlight-design.md` 取代；本文仅保留用于历史决策追溯，不再作为当前实现依据。

日期：2026-07-25

## 背景

QA/Agent 问答模块已完成，回答中包含引用卡片（`CitationCard`），展示了引用标签、论文标题、页码和支持声明。引用卡片已包含“查看论文位置”链接，指向 `/papers/{paperId}?page={pageNo}&paragraphId={paragraphId}`。

但当前存在两个问题：

1. **论文详情页 PDF 预览不可靠**：`PdfPreviewPanel` 使用 `fetch` 下载完整 PDF 为 Blob，再通过 `URL.createObjectURL` 交给 `<iframe>` 渲染。大文件下载慢，且 iframe 内无法叠加高亮层。
2. **引用跳转链路未接通**：论文详情页 `targetPageNo={null}` 硬编码，不读取 URL 的 `page` 参数；无 bbox 叠加高亮能力。

对照 TDD §9.8 和 MVP 退出标准 §12.3，CITE-E2E-001（点击引用跳转 PDF，高亮 bbox）为 P0 需求，当前尚未实现。

## 目标

1. 修复论文详情页 PDF 预览，使用 `react-pdf` 替代 blob+iframe，实现可靠渲染。
2. 论文详情页读取 URL 的 `page` 参数，自动翻到对应页。
3. 点击引用后，在 PDF 对应页上根据 `bbox_json` 叠加半透明高亮矩形。
4. 引用高亮不串页：只有当前页的段落 bbox 才渲染（CITE-E2E-002）。

## 非目标

- 不修改 `qa_citations` 表结构或 `bbox_json` 字段格式。
- 不修改后端 `GET /api/v1/papers/{paperId}/file` 接口——PDF 文件流已可用，本次只改前端渲染方式。
- 不实现 PDF 缩放、旋转、文本选择等高级阅读器功能——只保证页面渲染 + 高亮。
- 不新增后端 API——`CitationCard` 已有的 `getCitation` 调用（`GET /api/v1/citations/{citationId}`）返回 `bbox` 数组，前端直接消费。

## 方案选择

**PDF 渲染引擎：`react-pdf`**

对比：

| 方案 | 优点 | 缺点 |
|---|---|---|
| 浏览器 `<iframe>` + `#page=N` | 零依赖 | 无法叠加高亮层；blob 下载慢 |
| PDF.js (`pdfjs-dist`) 裸用 | 完全控制 | API 繁琐，需手动管理 worker 和 canvas |
| `react-pdf`（封装 pdfjs-dist） | React 声明式 API，内置 page 导航，Canvas 可叠加 DOM 层 | 新增依赖 |

选择 `react-pdf`：它是 PDF.js 的 React 封装，提供 `<Document>` 和 `<Page>` 组件，可在 `<Page>` 外层叠加绝对定位的 `<div>` 画高亮矩形，实现 bbox 叠加。

**高亮定位方式：CSS 绝对定位覆盖 Canvas**

PDF.js 渲染的 Canvas 尺寸和 PDF 内部坐标之间的映射通过 `react-pdf` 的 `onRenderSuccess` 回调获取实际渲染尺寸，按比例换算 bbox 坐标到像素位置，用绝对定位 `<div>` 覆盖。

## 数据流

### 现有数据

```
qa_citations.bbox_json → JSON 数组 [x0, y0, x1, y1]（PDF 坐标系，左下角原点，单位 pt）
qa_citations.page_no    → 引用所在页码
qa_citations.paper_id   → 目标论文
qa_citations.paragraph_id → 目标段落
```

### 引用点击 → PDF 高亮流程

```
用户在 QA 回答中点击引用卡片“查看论文位置”
  → 浏览器导航到 /papers/{paperId}?page={pageNo}&paragraphId={paragraphId}&citationId={citationId}
  → PaperDetailPage 读取 URL 参数: page, citationId
  → PaperDetailPage 调用 getPaperDetail(paperId) + getCitation(citationId)
  → PaperReaderLayout 接收 targetPageNo 和 citationBbox
  → PdfPreviewPanel (react-pdf) 翻到第 targetPageNo 页
  → 在该页 Canvas 上层叠加 bbox 坐标对应的高亮矩形
```

### bbox 坐标转换

PDF 坐标系（左下角原点，单位 pt）→ 屏幕像素坐标：

```
scale = canvas.width / page.view[2]   // canvas 实际宽度 / PDF 页面宽度
x_px = bbox[0] * scale
y_px = (page.view[3] - bbox[3]) * scale  // 翻转 Y 轴（左下→左上）
w_px = (bbox[2] - bbox[0]) * scale
h_px = (bbox[3] - bbox[1]) * scale
```

## 组件变更

### 新增文件

- `main/frontend/src/components/paper/PdfViewer.tsx`：react-pdf 渲染组件，支持翻页和高亮叠加。
- `main/frontend/src/components/paper/PdfHighlightLayer.tsx`：高亮层，接收 bbox 数组和页码，在对应 Canvas 上叠加矩形。

### 修改文件

- `main/frontend/src/components/paper/PdfPreviewPanel.tsx`：从 blob+iframe 改为使用 `PdfViewer`。
- `main/frontend/src/app/papers/[id]/page.tsx`：读取 URL 的 `page` 和 `citationId` 参数，请求 `getCitation`，传给 `PaperReaderLayout`。
- `main/frontend/src/components/paper/PaperReaderLayout.tsx`：新增 `citationBbox` prop，传给 `PdfPreviewPanel`。

### 删除/替换

- `PdfPreviewPanel` 内部的 blob fetch + `URL.createObjectURL` 逻辑移除，改为传递 `paperId` 和 `targetPageNo` 给 `PdfViewer`。
- PDF 文件流不再通过 `getPaperFileBlob` 全量下载，改为 `react-pdf` 直接请求 `/api/v1/papers/{paperId}/file`（利用 Next.js rewrite 代理，请求自动带 Browser Cookie/session-based auth；如果 auth 仅支持 Bearer token，则使用 `react-pdf` 的 `options.httpHeaders` 注入 token）。

## 边界情况

- **无 bbox 数据**：仅翻页，不高亮。`CitationDetail.bbox` 为 `null` 时只显示定位提示“已定位到第 N 页引用位置”。
- **多 bbox（跨页引用）**：如果一条引用跨页，取 `pageNo` 对应的那个 bbox；如果同一页有多个 bbox 段落，全部渲染高亮。
- **PDF 加载失败**：显示错误状态，和当前 `PdfPreviewPanel` 错误处理一致。
- **大 PDF 性能**：`react-pdf` 默认只渲染当前页（非所有页），200MB 文件不影响加载速度。
- **串页检查**：高亮层只在 `currentPage === targetPageNo` 时渲染，翻页后自动消失。
- **缩放适配**：窗口 resize 或 `react-pdf` `scale` 参数变化时重新计算高亮位置（通过 `onRenderSuccess` 回调）。

## 验收标准

对齐 TDD §9.8：

| TDD 编号 | 验收项 | 验证方式 |
|---|---|---|
| CITE-E2E-001 | 点击引用 → PDF 打开对应页并高亮 bbox | 人工点击引用卡片，确认 PDF 翻到正确页、矩形高亮出现在段落区域 |
| CITE-E2E-002 | 引用高亮不串页 | 多页 PDF 点击第 3 页引用，确认高亮仅在第 3 页出现；翻到第 2 或第 4 页无高亮 |

## 风险

- **react-pdf auth 问题**：`react-pdf` 通过 `fetch` 加载 PDF，需注入 `Authorization: Bearer` 头。`pdfjs-dist` 支持 `httpHeaders` 选项，可以传入 token。
- **坐标映射精度**：PDF 内部坐标（pt）到屏幕像素的映射依赖 `onRenderSuccess` 的 `canvas.width`，不同 DPI 设备需要验证。测试时需覆盖 1x 和 2x 设备像素比。
