# PaperX 引用定位与 PDF 高亮（v2）设计

> 已被 `docs/superpowers/specs/2026-08-13-dynamic-pdf-citation-highlight-design.md` 取代；本文仅保留用于历史决策追溯，不再作为当前实现依据。

日期：2026-07-27

## 背景

QA/Agent 问答模块已完成。`CitationCard` 的「查看论文位置」链接指向 `/papers/{paperId}?page={pageNo}&paragraphId={paragraphId}`。`PaperReaderLayout` 已能根据 URL 读取 `page` 参数并以 `<iframe src="blob:#page=N">` 渲染对应页，同时显示「已定位到第 N 页引用位置」和 `citationBbox` 文本提示。

但当前仍不满足 TDD 中两条 P0 验收项：

- `CITE-E2E-001`：点击引用跳转 PDF，并在 PDF 上高亮 bbox。
- `CITE-E2E-002`：高亮不串页。

`docs/superpowers/specs/2026-07-25-citation-pdf-highlight-design.md` 提出的 `react-pdf` 方案在 Next.js 15 dev 持续触发 `Object.defineProperty called on non-object`，legacy 构建与 webpack alias 修复均失败；该 spec 与实施计划已无法落地。`docs/superpowers/specs/2026-07-25-citation-pdf-highlight.md` 实施计划同时失效。

本设计在不引入 PDF.js 前端栈的前提下重新实现 `CITE-E2E-001/002`。

## 目标

1. 论文详情页根据 URL `page` 自动跳到目标页，保持现有 iframe 翻页方案不变。
2. 点击 QA 引用时，论文页在引用卡片与论文阅读区同步呈现「引用在 PDF 中的位置」，并最终在 PDF 上叠加高亮矩形。
3. 高亮只在目标页渲染；翻到其它页自动消失（CITE-E2E-002）。
4. 不引入 `react-pdf`、`pdfjs-dist` 或类似前端 PDF 渲染依赖。

## 非目标

- 不修改 `qa_citations` 表结构、`bbox_json` 字段格式或 `CitationDetail` 字段。
- 不修改 Backend `GET /api/v1/papers/{paperId}/file` 的语义，仅在该控制器旁新增只读页面渲染端点。
- 不引入服务端 PDF 编辑、旋转、加密或文本提取能力。
- 不实现 PDF 缩放、滚动同步、批注、文本选择等高级阅读器功能。
- 不替换现有 iframe 渲染方案；iframe 仍作为整本 PDF 浏览入口保留。
- 不引入 GPU 或外部 PDF 渲染服务。

## 阶段划分

| 阶段 | 目标 | 主要产物 | TDD 对应 |
|---|---|---|---|
| 1 | 在引用卡片与论文页提供「引用在 PDF 中的位置」可视化，绕开 PDF.js 依赖。 | `CitationMapPanel.tsx` + 单测；扩展 `CitationCard` 跳转链 | `CITE-E2E-001` 视觉层预备 |
| 2 | Backend 提供按页渲染 PDF 为 PNG 的内部接口，依赖 `org.apache.pdfbox:pdfbox`。 | `PaperPageRenderer`、`PaperPageRenderController`、`PaperRenderApiTest` | 接口前置 |
| 3 | 前端 `HighlightedPdfPage` 获取当前页 PNG，按 URL `page` + 引用 `bbox` 叠加高亮矩形；翻页后高亮自动消失。 | `HighlightedPdfPage.tsx` + 单测；扩展 `apiClient`；扩展 `PaperReaderLayout` | `CITE-E2E-001`、`CITE-E2E-002` |

阶段 1 与阶段 3 由 `brainstorming` 与 `writing-plans` 文档分别落地。阶段 2 与阶段 3 的实施顺序由用户在阶段 2 实施计划批准时确认；本设计阶段不规定先后。

## 关键设计决定

### 阶段 1：引用位置可视化

- 新增组件 `CitationMapPanel`：
  - 接收 `citations: Array<{ paperId: Id; pageNo: number; bbox: number[] }>`。
  - 为每个引用画一个 200×260 像素的浅色矩形框，内部按 `[x0,y0,x1,y1]` 与页面尺寸（默认 612×792 pt）归一化到 `[0,1]`，再乘以矩形框尺寸绘制半透明矩形。
  - 标注论文标题、页码与 bbox 原始值。
- `CitationCard` 跳转链追加 `citationId`：
  - 旧值：`/papers/{paperId}?page={pageNo}&paragraphId={paragraphId}`
  - 新值：`/papers/{paperId}?page={pageNo}&paragraphId={paragraphId}&citationId={citationId}`
  - 跳转链 1 字段为可空；不存在 `citationId` 时维持旧格式，向后兼容。
- `PaperReaderLayout` 在目标页段落下方显示「引用坐标（PDF pt）：[x0, y0, x1, y1]」。此提示文本已存在，本阶段仅保留并加引用面板锚点。
- 单元测试：
  - 给定 bbox `[100,200,300,400]`、页面 `612×792`，断言矩形像素位置符合公式；给定 `bbox=null` 时面板降级为「无 bbox 提示」。

### 阶段 2：Backend 按页渲染

- 新增 Maven 依赖：

  ```xml
  <dependency>
      <groupId>org.apache.pdfbox</groupId>
      <artifactId>pdfbox</artifactId>
      <version>3.0.3</version>
  </dependency>
  ```

  优先 `3.x`；若与 Java 21 / Spring Boot 3.4.1 不兼容，回退 `2.0.x`。版本选择由阶段 2 实施计划在调研任务中确认并记录。

- 新增 `PaperPageRenderer`（`com.paperx.paper`）：
  - 构造注入 `PaperObjectStorage`、`PaperRepository`、`ObjectMapper`。
  - 方法签名：

    ```java
    byte[] render(Long paperId, int pageNo, int widthPx);
    ```

    - 通过 `PaperObjectStorage.getObject` 读取 PDF 字节流。
    - 通过 `PaperRepository.findOwnedPaper(paperId, userId)` 校验论文归属（仅本人可渲染）。
    - 校验 `paper.status == PARSED`，否则抛 `PaperNotRenderableException` → HTTP `415 PAPER_NOT_RENDERABLE`。
    - 使用 PDFBox `Loader.loadPDF(bytes)` → `PDDocument` → `PDFRenderer` → `renderImage(pageIndex, scale)`。
    - `scale = widthPx / pageWidthPt`，向下取整不小于 1；输出 PNG。
    - 内部 LRU 缓存（容量 64，按 `(paperId, pageNo, widthPx)` 缓存 byte[]）。
  - 异常映射：
    - `IOException` → `502 PAPER_RENDER_FAILED`
    - `IndexOutOfBoundsException`（页码越界）→ `404 PAPER_PAGE_NOT_FOUND`

- 新增 `PaperPageRenderController`：
  - 路由 `GET /api/v1/papers/{paperId}/pages/{pageNo}/render?width=1200`
  - 权限：复用现有 `PaperController.requireOwned(paperId, username)`。
  - 默认 `width=1200`；`400 PAPER_RENDER_INVALID_WIDTH` 当 `width` 不在 `[400, 2400]`。
  - 响应：`Content-Type: image/png`，直接返回字节流。
  - 单元测试 `PaperRenderApiTest`：
    - `PAPR-INT-001`：fixture PDF 请求第 1 页，返回 PNG magic bytes。
    - `PAPR-INT-002`：请求不存在的 `paperId` → 404。
    - `PAPR-INT-003`：请求不存在的 `pageNo` → 404。
    - `PAPR-INT-004`：请求 `paper.status=FAILED` → 415。
    - `PAPR-INT-005`：请求 `paper.status=PARSED` 但 PDF 加密 → 502。
    - `PAPR-UNIT-001`：纯 mock `PaperPageRenderer` → controller 正确序列化 PNG。

- LRU 缓存在 Spring `@Component` 内由 `PaperPageRenderer` 自身维护；不依赖 Redis，避免引入新中间件依赖。

### 阶段 3：前端叠加高亮

- 新增 `HighlightedPdfPage`（`com/paperx/.../components/paper`）：
  - Props：

    ```ts
    type HighlightedPdfPageProps = {
      paperId: Id;
      pageNumber: number;
      bboxes: Array<{ pageNo: number; bbox: number[] }>;
      className?: string;
    };
    ```

  - 渲染：
    - `<img>` 元素从 `apiClient.getPaperPageRender(paperId, pageNumber, 1200)` 加载。
    - 容器为 `position: relative`；高亮层绝对定位。
    - 仅渲染 `bboxes` 中 `pageNo === pageNumber` 的项；其余丢弃，满足 `CITE-E2E-002`。
  - bbox 像素换算（与阶段 1 公式一致，但分辨率来自 `naturalWidth` / `naturalHeight`）：

    ```ts
    const pageWidthPt = 612;
    const pageHeightPt = 792;
    const scaleX = naturalWidth / pageWidthPt;
    const scaleY = naturalHeight / pageHeightPt;
    left = bbox[0] * scaleX;
    top = (pageHeightPt - bbox[3]) * scaleY;
    width = (bbox[2] - bbox[0]) * scaleX;
    height = (bbox[3] - bbox[1]) * scaleY;
    ```

  - 当 `bboxes` 为空时只显示图像。
  - 单测 `HighlightedPdfPage.test.tsx`：
    - mock `apiClient.getPaperPageRender` 返回 1×1 PNG，断言 `<img>` 接收的 URL 含 `pages/3/render?width=1200`。
    - 给定 `pageNumber=2`、`bboxes=[{pageNo:3, bbox:[…]}]` 时，高亮层不渲染。

- `PaperReaderLayout`：
  - 接收新 prop `citationBbox?: { pageNo: number; bbox: number[] } | null`。
  - 当存在 `citationBbox` 且当前页为 `citationBbox.pageNo` 时，渲染 `<HighlightedPdfPage>` 替换 `PdfPreviewPanel`。
  - 当不存在 `citationBbox` 时继续渲染 `PdfPreviewPanel`，保持 iframe 浏览。
  - 注：阶段 3 完成后，`PdfPreviewPanel` 仍保留作为整本 PDF 浏览入口，但论文详情页默认隐藏；用户可点击「打开整本 PDF」按钮切回 iframe。

- `apiClient` 新增：

  ```ts
  getPaperPageRender(paperId: Id, pageNumber: number, width: number): Promise<Blob>
  ```

  实现为 `fetch /api/v1/papers/{paperId}/pages/{pageNumber}/render?width={width}`，附加 Bearer token 并返回 `Blob`。

- `page.tsx`：
  - 读取 `citationId`；若存在则并行调用 `apiClient.getCitation(citationId)`，仅在归属当前论文时把 `bbox` 传给 `PaperReaderLayout`。
  - 不一致（`citation.paperId !== paperId`）时静默忽略，避免泄露引用存在性。

- `CitationCard` 跳转链追加 `citationId` 参数。

## 数据流

```text
QA 回答
  → CitationCard onClick "查看论文位置"
  → navigate /papers/{paperId}?page={pageNo}&paragraphId={paragraphId}&citationId={citationId}
  → PaperDetailPage: getPaperDetail(paperId) + getCitation(citationId)
  → PaperReaderLayout 接收 targetPageNo 与 citationBbox
  → 当前 pageNo === citationBbox.pageNo:
       <HighlightedPdfPage paperId pageNumber bboxes=[citationBbox]>
         apiClient.getPaperPageRender → GET /api/v1/papers/{paperId}/pages/{pageNo}/render?width=1200
         <img src={blobUrl}>
         <div class="highlight" style={...}>覆盖 bbox</div>
  → 当前 pageNo !== citationBbox.pageNo:
       <PdfPreviewPanel> 仍渲染 iframe#page=currentPage，仅翻页不显示高亮
```

## 边界情况

- `citationBbox.bbox` 为 `null`：仅显示「无 bbox 提示」，不渲染高亮；阶段 3 的 `HighlightedPdfPage` 仍加载图像以避免回退。
- 多页 PDF + 跨页引用：当前仅渲染当前页对应的 bbox，其它页 bbox 自动丢弃；UI 提示「引用跨页」。
- 加密 PDF：Backend 返回 `502 PAPER_RENDER_FAILED`，前端 `HighlightedPdfPage` 显示占位提示。
- `width` 参数越界：Backend 返回 `400 PAPER_RENDER_INVALID_WIDTH`，前端回落默认 `1200`。
- 浏览器缓存：`<img>` 默认会缓存 PNG；阶段 3 在引用切换时主动 `URL.revokeObjectURL` 旧 blob。
- 1x / 2x DPR：`<img>` `naturalWidth` 与 DPR 解耦，换算用 `naturalWidth`/`naturalHeight` 而非 CSS 像素。
- 引用归属不一致：Backend `requireOwned` 校验；前端再次 `citation.paperId !== paperId` 静默忽略。

## 验收标准

| TDD 编号 | 验收项 | 验证方式 |
|---|---|---|
| `CITE-E2E-001` | 点击引用 → PDF 打开对应页并高亮 bbox | 单元测试覆盖 URL 解析与高亮像素位置；手动点击引用确认 |
| `CITE-E2E-002` | 引用高亮不串页 | 单测断言 `pageNumber` 过滤；手动翻页确认 |
| `PAPR-INT-001/002/003/004/005` | Backend 页面渲染端点契约 | `PaperRenderApiTest` |
| `PAPR-UNIT-001` | 控制器返回字节流 | `PaperRenderApiTest` |

## 风险与缓解

| 风险 | 缓解 |
|---|---|
| PDFBox 与 Spring Boot 3.4.1 / Java 21 不兼容 | 阶段 2 实施计划 Task 1 设独立调研任务；不兼容时回退 `2.0.x` 或 `pdfbox-tools` |
| PDFBox 启动慢 | 仅在请求渲染时初始化；LRU 缓存 `(paperId, pageNo, width)` |
| 加密 PDF 渲染失败 | `502 PAPER_RENDER_FAILED`，UI 占位提示 |
| 大 PDF（200MB）渲染慢 | LRU 64 容量限制；同页同尺寸命中缓存 |
| `citationId` 引用其它论文 | 前端 + 双重 Backend 校验 |
| 浏览器 `<img>` 缓存导致旧引用高亮残留 | 引用切换时 `URL.revokeObjectURL` |
| PDFBox 安全警告 `WARNING: An illegal reflective access operation has occurred` | 阶段 2 调研任务记录；可加 `--add-opens` JVM 参数 |
| Backend 渲染并发阻塞 | PDFBox 是 CPU 密集；通过限流或同步锁避免线程爆炸（实现细节由阶段 2 调研决定） |

## 全局约束（实施计划将引用）

- 不引入 `react-pdf`、`pdfjs-dist` 或其它前端 PDF 渲染库。
- 不修改 `qa_citations` 表结构。
- 不修改 `qa_citations.bbox_json` 字段语义。
- Backend 渲染端点仅本人可访问。
- 前端仅在当前页叠加高亮。
- 全程 TDD：先写失败测试，再写最小实现，最后再实现下一阶段。
- 任何依赖新增/删除/升级，必须同步更新 `SETUP.md`。

## 文件结构

### 新建

- `main/backend/src/main/java/com/paperx/paper/PaperPageRenderer.java`
- `main/backend/src/main/java/com/paperx/paper/PaperPageRenderController.java`
- `main/backend/src/test/java/com/paperx/paper/PaperRenderApiTest.java`
- `main/frontend/src/components/citation/CitationMapPanel.tsx`
- `main/frontend/src/components/paper/HighlightedPdfPage.tsx`
- `main/frontend/src/tests/CitationMapPanel.test.tsx`
- `main/frontend/src/tests/HighlightedPdfPage.test.tsx`

### 修改

- `main/backend/pom.xml`（新增 PDFBox 依赖）
- `main/frontend/src/lib/api.ts`（新增 `getPaperPageRender`）
- `main/frontend/src/components/paper/PaperReaderLayout.tsx`
- `main/frontend/src/components/citation/CitationCard.tsx`
- `main/frontend/src/app/papers/[id]/page.tsx`
- `E:\paperX\SETUP.md`
- `E:\paperX\AGENTS.md`

### 不变更

- `main/frontend/src/components/paper/PdfPreviewPanel.tsx`：保留 iframe 方案作为整本浏览入口；阶段 3 仅在论文详情页默认改用 `HighlightedPdfPage`。
- `docs/superpowers/specs/2026-07-25-citation-pdf-highlight-design.md` 与同名实施计划：标记为废弃，但保留文件以追溯历史。

## 提交策略

- 本次提交按三阶段拆分；阶段 1、阶段 2、阶段 3 各自独立提交。
- 阶段 1 提交：`CitationMapPanel` + 跳转链 + 单测。
- 阶段 2 提交：`PaperPageRenderer` + 控制器 + 单测 + `pom.xml`。
- 阶段 3 提交：`HighlightedPdfPage` + `apiClient.getPaperPageRender` + `PaperReaderLayout` 切换 + `page.tsx` 引用加载。
- `SETUP.md` 与 `AGENTS.md` 跟随阶段 2/3 同步更新。

## 不变更项与向后兼容

- `PdfPreviewPanel` 的 iframe 方案保留；阶段 3 切换后允许通过 UI 切换按钮回到 iframe。
- `CitationCard` 跳转链在 `citationId` 缺失时回退为旧格式，不破坏旧链接。
- `PaperReaderLayout` 的 `targetParagraphId` 保留语义，不变。

## 验证矩阵

- 单元测试：
  - `CitationMapPanel.test.tsx`：bbox 像素换算、空 bbox 提示。
  - `HighlightedPdfPage.test.tsx`：URL 拼接、跨页过滤、bbox 像素换算、空 bboxes 不渲染。
  - `PaperRenderApiTest`：PDFBox 端到端 + 控制器 + 权限。
- 手工验收：
  - QA 回答 → 点击引用 → 论文详情页跳到目标页 → 页面叠加高亮矩形 → 翻到下一页高亮消失 → 翻回高亮重新出现。
- 全量回归：
  - 前端 `npx vitest run` 全绿。
  - Backend `mvn test` 全绿。
  - AI 服务 `pytest` 全绿（本次不涉及 AI 服务）。
