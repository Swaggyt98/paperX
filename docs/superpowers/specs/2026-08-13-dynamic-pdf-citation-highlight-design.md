# PaperX PDF.js 动态引用高亮设计

日期：2026-08-13

## 1. 背景

PaperX 已完成段落级引用与 PDF 定位的 MVP 链路，但当前实现是为满足 `CITE-E2E-001/002` 而收敛的临时方案：

- AI fallback parser 使用 pypdf 文本 run 和估算字符宽度，合并生成单个段落 `bbox`；
- Spring Boot 使用 PDFBox 将目标页渲染为 PNG；
- Next.js 在单页图片上按固定 `612×792` 页面尺寸覆盖一个绝对定位矩形；
- 无引用时仍使用浏览器 iframe 预览整本 PDF；
- 阅读器不支持连续滚动、原生文字选择、动态缩放或旋转后的坐标同步。

该实现可以完成“跳转到目标页并显示区域”，但高亮可能覆盖整个段落大矩形，且不能形成完整的在线 PDF 阅读体验。项目仍处于测试阶段，用户允许删除现有知识库、论文和关联业务数据，仅保留可登录账号，因此本次采用破坏式契约替换，不保留旧 bbox 或旧渲染链的兼容代码。

本设计取代以下历史设计中与 PDF 渲染和 bbox 高亮有关的决策：

- `docs/superpowers/specs/2026-07-25-citation-pdf-highlight-design.md`
- `docs/superpowers/specs/2026-07-27-citation-pdf-highlight-v2-design.md`
- `docs/superpowers/specs/2026-07-27-ai-parser-bbox-design.md`

历史文档保留用于决策追溯，但实现完成后不再作为当前架构依据。

## 2. 需求依据

本设计对应：

- PRD §5.1：PDF 在线预览、段落级引用、点击引用跳转 PDF 对应页并高亮段落；
- PRD §13：引用关联论文、页码、段落、原文片段与 PDF 位置；
- TDD `PARSER-INT-002`：解析结果保留页码和位置；
- TDD `CITE-API-001`：引用详情返回原文与定位信息；
- TDD `CITE-INT-001`：引用关联的段落必须归属同一论文；
- TDD `CITE-E2E-001`：点击引用后打开对应页并高亮原文；
- TDD `CITE-E2E-002`：高亮不能串页；
- TDD `FE-E2E-004`：论文详情页展示可用的 PDF 在线阅读区域。

## 3. 目标

1. 使用 PDF.js 在 Next.js 中提供连续滚动的在线 PDF 阅读器。
2. 每页提供 Canvas、Text Layer 和 Citation Highlight Layer，允许原生文字选择。
3. 将引用位置升级为逐行矩形，使多行引用呈现为多条贴合文字的高亮。
4. 点击引用后自动滚动到目标页和首个高亮行。
5. 高亮在连续滚动、页面缩放、阅读区 resize 和 0°/90°/180°/270° 旋转后仍与原文贴合。
6. 支持大文件的 HTTP Range 按需加载和可见页渲染，避免全量下载和同时保留全部 Canvas。
7. 清除 PDFBox 单页 PNG、iframe、固定 Letter 页面尺寸和旧 bbox 契约。
8. 保持解析器无关的位置契约，本轮以 PyMuPDF 落地，后续可替换为 MinerU。

## 4. 非目标

- 不实现全文搜索。
- 不实现用户批注编辑、批注持久化或写回 PDF。
- 不实现书签、缩略图侧栏或目录导航。
- 不保存用户缩放和旋转偏好。
- 不在本轮接入 MinerU；只保证 `ParserProvider` 和位置模型允许后续无侵入替换。
- 不支持 multipart 多区间 HTTP Range；仅支持 PDF.js 所需的单区间请求。
- 不兼容或迁移旧 bbox 数据；现有测试业务数据在功能验收后清理。

## 5. 方案选择

### 5.1 采用：PDF.js 阅读器 + 服务端行级位置数据

AI 服务提取段落与行级位置，Backend 持久化解析结果并在创建引用时复制位置快照，Frontend 使用 PDF.js viewport 将标准 PDF 坐标转换到当前页面视口。

选择原因：

- 位置在解析阶段确定，浏览器无需重新匹配引用原文；
- 对断词、连字、双栏和前后端文本归一化差异更稳定；
- 引用详情是自包含快照，论文重解析不会改变历史引用位置；
- PDF.js viewport 原生处理页面尺寸、缩放和旋转。

### 5.2 不采用：浏览器匹配 Text Layer

只返回页码和原文，由浏览器在 PDF.js Text Layer 中查找字符串并使用 DOM Range 高亮。该方案数据库改动较少，但容易受断词、连字符、连字、编码和解析器文本差异影响，不能满足可靠溯源要求。

### 5.3 不采用：嵌入 PDF.js Generic Viewer

通用 Viewer 已包含完整阅读能力，但深度依赖其内部 DOM 与事件，难以与现有 Next.js 鉴权、页面布局和引用状态稳定集成，升级成本较高。

## 6. 总体架构

```text
PDF 原文件（MinIO）
        ↓
ParserProvider
  ├─ PyMuPDFParser（本轮）
  └─ MinerUParser（后续）
        ↓
统一 DocumentParseResult
  ├─ paragraph text
  ├─ pageNo
  └─ location
       ├─ pageWidth / pageHeight
       ├─ sourceRotation
       └─ lineRects[]
        ↓
Spring Boot 回调校验与持久化
        ↓
问答创建引用时复制 location 快照
        ↓
Next.js PDF.js 连续阅读器
  ├─ Canvas Layer
  ├─ Text Layer
  └─ Citation Highlight Layer
```

模块职责：

- AI `parser`：输出段落文本和解析器无关的位置结构；
- Backend `paper`：校验解析回调并持久化段落位置；
- Backend `qa`：保存回答引用时复制位置快照；
- Backend `citation`：执行归属校验并返回引用详情；
- Backend `paper`：授权并以完整响应或单区间 Range 返回 PDF 原文件；
- Frontend `paper`：加载和渲染 PDF、维护页面、缩放、旋转和可见性；
- Frontend `citation`：将引用 ID 导航到论文阅读器，不自行解释坐标。

## 7. 解析器设计

### 7.1 ParserProvider 边界

`ParserProvider` 的输出结构是系统边界，不能暴露 PyMuPDF 或 MinerU 的私有对象。PyMuPDF 和未来 MinerU 都必须转换为相同的 `DocumentParseResult`。

本轮新增 `PyMuPDFParser`，替换当前 pypdf 字符宽度估算路径。PyMuPDF 使用结构化文本输出提取 block、line、span 和每行位置。扫描页或无法提取文本的页面不生成猜测位置。

后续 MinerU 优化只需要：

1. 实现 `MinerUParser`；
2. 将 MinerU 的段落和版面位置转换为统一 `location`；
3. 通过同一 ParserProvider 契约测试。

Backend、数据库和 Frontend 不因解析器切换而修改。

### 7.2 标准位置坐标

位置统一保存为未旋转页面的标准 PDF 用户空间：

- 原点位于左下角；
- 单位为 point；
- 矩形顺序为 `[x0, y0, x1, y1]`；
- `x1 > x0` 且 `y1 > y0`；
- 页面原始旋转单独保存在 `sourceRotation`；
- 页面尺寸来自实际 page box，不使用固定 `612×792`。

PyMuPDF 返回的未旋转、左上角原点坐标通过 `Page.transformation_matrix` 的逆矩阵转换为标准 PDF 用户空间。

### 7.3 位置契约

```json
{
  "pageNo": 3,
  "pageWidth": 612.0,
  "pageHeight": 792.0,
  "sourceRotation": 0,
  "lineRects": [
    [72.1, 650.2, 518.4, 665.8],
    [72.1, 631.9, 430.6, 647.5]
  ]
}
```

约束：

- `pageNo >= 1`；
- `pageWidth`、`pageHeight` 是正有限数；
- `sourceRotation` 只能为 `0/90/180/270`；
- `lineRects` 至少包含一个矩形时才表示可精确定位；
- 所有矩形值必须是有限数并位于页面范围内；
- 行矩形按阅读顺序保存；
- 同一段落不能跨页；跨页内容拆为不同段落。

## 8. 数据模型与 API 契约

### 8.1 数据库

项目尚未投入使用，用户已授权清空测试业务数据并仅保留可登录账号，因此本轮不增加“先建 bbox、再删除 bbox”的兼容 migration。直接修正尚处于开发期的基线 schema：

- `V7__paper_paragraphs.sql` 将位置列定义为 `location_json JSON NULL`；
- `V10__qa_schema.sql` 将引用位置列定义为 `location_json JSON NULL`；
- 当前 schema、Java DTO、Python model 和 TypeScript type 中不再出现旧 bbox 字段。

既有本地数据库不能继续复用原 Flyway checksum。实施时先记录唯一需要保留的账号和角色信息，再删除测试 schema/volume，使用修正后的 migration 从空库重建，最后通过正常认证数据写入路径重新创建可登录账号。不保留双写、回读、旧格式转换或 drop-column 迁移。

### 8.2 解析回调

解析回调中的 paragraph 从：

```json
{ "pageNo": 3, "paragraphIndex": 2, "text": "...", "bbox": [...] }
```

替换为：

```json
{
  "pageNo": 3,
  "paragraphIndex": 2,
  "text": "...",
  "location": {
    "pageNo": 3,
    "pageWidth": 612.0,
    "pageHeight": 792.0,
    "sourceRotation": 0,
    "lineRects": [[72.1, 650.2, 518.4, 665.8]]
  }
}
```

Backend 对结构和数值执行确定性校验，非法位置使解析回调失败，不能将错误几何数据写入数据库。

### 8.3 引用快照

QA 保存引用时，从已验证的 `paper_paragraphs.location_json` 复制到 `qa_citations.location_json`。引用查询使用快照，不回查段落的当前位置内容。

`GET /api/v1/citations/{citationId}` 返回：

```json
{
  "citationId": 6301,
  "quoteText": "...",
  "paperId": 4001,
  "paperTitle": "paper.pdf",
  "paragraphId": 7001,
  "pageNo": 3,
  "location": {
    "pageNo": 3,
    "pageWidth": 612.0,
    "pageHeight": 792.0,
    "sourceRotation": 0,
    "lineRects": [[72.1, 650.2, 518.4, 665.8]]
  }
}
```

引用查询继续执行用户、问答会话、知识库和论文归属校验。

## 9. PDF 文件 Range 传输

`GET /api/v1/papers/{paperId}/file` 保持原路由和权限语义，新增单区间 Range 支持。

### 9.1 完整请求

- 返回 `200 OK`；
- `Content-Type: application/pdf`；
- `Content-Length: <file-size>`；
- `Accept-Ranges: bytes`；
- `Content-Disposition: inline`。

### 9.2 单区间请求

- 支持 `bytes=start-end`、`bytes=start-` 和 `bytes=-suffixLength`；
- 返回 `206 Partial Content`；
- 返回准确的 `Content-Range` 和 `Content-Length`；
- MinIO 使用 `offset + length` 读取，不先下载完整对象。

### 9.3 非法请求

- 越界或不可满足的范围返回 `416 Range Not Satisfiable`；
- 多区间请求明确返回不支持，不实现 multipart range；
- 所有路径都必须先完成论文所有权校验。

`PaperObjectStorage` 增加最小的 range 读取能力，不新增独立服务或缓存层。

## 10. Frontend 阅读器设计

### 10.1 组件结构

```text
PdfDocumentViewer
├── PdfToolbar
│   ├── 当前页 / 总页数
│   ├── 缩小 / 放大 / 适合宽度
│   └── 顺时针 / 逆时针旋转
└── PdfScrollContainer
    └── PdfPageView × N
        ├── Canvas Layer
        ├── Text Layer
        └── CitationHighlightLayer
```

- `PdfDocumentViewer`：加载文档，维护缩放、用户旋转、当前页和引用目标；
- `PdfToolbar`：只提供本轮需要的阅读控制；
- `PdfPageView`：维护单页占位、可见性、RenderTask 和三层渲染；
- `CitationHighlightLayer`：只负责将目标页 `lineRects` 转换为 viewport 矩形并渲染。

### 10.2 PDF.js 集成

- 使用 `pdfjs-dist` display API，不使用 `react-pdf`；
- 组件仅在客户端加载，避免 SSR 访问 DOM；
- PDF Worker 与主包使用锁定的完全相同版本并本地托管；
- PDF URL 通过 `httpHeaders` 携带 Bearer Token；
- Text Layer 和 Canvas 使用同一个 viewport；
- Canvas 按 `devicePixelRatio` 提升清晰度，CSS 尺寸仍使用 viewport 尺寸。

### 10.3 连续滚动和可见页渲染

- 所有页面按顺序创建轻量占位容器；
- 初次获得每页尺寸后保留稳定占位高度；
- `IntersectionObserver` 只激活可视页和前后各一页；
- 离开缓冲区后取消 RenderTask、释放 Canvas 像素和 Text Layer DOM；
- 页面占位尺寸继续保留，滚动条不得跳动；
- 当前页取可见面积最大的页面。

### 10.4 引用跳转

引用链接继续使用：

```text
/papers/{paperId}?page={pageNo}&paragraphId={paragraphId}&citationId={citationId}
```

流程：

1. 页面并行加载论文详情和引用详情；
2. 校验引用 `paperId` 与当前论文一致；
3. 文档加载后挂载目标页；
4. 目标页完成 viewport 布局后，滚动到第一个高亮矩形附近；
5. 逐行渲染全部 `lineRects`；
6. 刷新页面时由 URL 恢复相同位置。

高亮 DOM 位于对应页面容器内部，普通滚动时自然随页面移动，不在 scroll 事件中逐帧重算坐标。

### 10.5 缩放、resize 与旋转

- 适合宽度根据阅读区宽度和页面自然宽度计算 scale；
- 手动缩放限制在合理范围并采用固定步长；
- resize 使用 `ResizeObserver` 更新适合宽度模式；
- 旋转以 90° 为步长；
- viewport rotation 为 PDF 页原始 rotation 与用户 rotation 的组合；
- `CitationHighlightLayer` 使用同一个 viewport 将 PDF 用户空间矩形转换为屏幕矩形；
- scale、rotation 或容器宽度变化时取消旧任务并防抖重绘可见页。

## 11. 异常与降级

- 有合法 location：滚动到目标行并逐行高亮；
- 有页码但 location 为空：滚动到目标页并提示“该引用暂无精确位置”，不绘制猜测矩形；
- 引用与论文不匹配或越权：不显示高亮，不泄露目标引用是否存在；
- PDF 损坏、加密或无法加载：显示稳定文档级错误，不回退 iframe；
- 单页渲染失败：仅该页显示重试入口，不影响其他页面；
- RenderTask 被新缩放或滚动状态取代：正常取消，不展示为错误；
- 扫描版页面无文字位置：保留页面阅读能力，但不伪造精确高亮。

## 12. 旧链路删除清单

实现时删除：

- `PaperPageRenderer`；
- `PaperPageRenderController`；
- PDFBox 页面渲染异常映射；
- PDFBox 页面渲染测试和专用 fixture；
- Backend `org.apache.pdfbox:pdfbox` 依赖；
- Frontend `HighlightedPdfPage`；
- Frontend `PdfPreviewPanel`；
- Frontend `CitationMapPanel`；
- `apiClient.getPaperPageRender`；
- 旧 bbox 类型、DTO、callback 字段和数据库列；
- 固定 `612×792` 与手动 Y 轴翻转；
- 旧高亮 CSS 和 bbox 展示文本；
- pypdf 字符宽度估算与合并段落 bbox 的代码；
- 对应失效测试。

如果 PDFBox 无其他生产用途，则依赖和全部相关代码一并移除。测试 PDF fixture 改为不依赖 PDFBox 的静态 fixture 或 AI 测试生成器。

## 13. 测试策略

### 13.1 AI 服务

覆盖 `PARSER-INT-002`：

- 多行段落输出多个行矩形；
- 页面尺寸和旋转正确；
- 横向页面转换正确；
- 双栏段落与行归属稳定；
- 扫描页或无文本页不估算位置；
- PyMuPDFParser 满足 ParserProvider 契约；
- 预留同一契约供未来 MinerUParser 使用。

### 13.2 Backend

- 解析回调接受合法 location；
- 拒绝非法页码、尺寸、旋转、NaN、Infinity、反向和越界矩形；
- 保存段落 location；
- 创建引用时复制 location 快照；
- 引用详情返回 location 并保持归属隔离；
- 完整 PDF 请求返回 `200`；
- 三种合法单区间 Range 返回 `206` 和正确字节；
- 越界 Range 返回 `416`；
- 空库 Flyway 验证 `location_json` 存在且 schema 从未创建旧 bbox 列。

### 13.3 Frontend 单元与组件测试

- 引用 URL 和引用详情加载；
- 多行高亮渲染；
- 非目标页不渲染高亮；
- viewport 坐标转换覆盖不同页面尺寸和四种旋转；
- 缩放和 resize 触发取消与重绘；
- 可见页激活、离屏页释放；
- 文档级和页面级错误状态；
- URL 刷新恢复目标引用。

### 13.4 浏览器 E2E 与人工验收

- 点击回答引用后滚动到目标页面和首行；
- 多行原文分别高亮；
- 连续滚动时高亮随页面移动；
- 50%、100%、150%、200% 缩放后仍贴合；
- 0°、90°、180°、270° 旋转后仍贴合；
- 横向页和不同尺寸页面定位正确；
- 高亮不串页；
- 100 页文档只保留可见页及相邻页的有效 Canvas；
- 离屏释放后滚动高度不跳变。

Playwright 比较 Text Layer 与 Highlight Layer 的矩形，允许不超过约 3px 的浏览器渲染误差。最终仍需使用真实 PDF 完成人工视觉验收。

### 13.5 全量回归

- Backend 全量测试；
- AI 服务全量 pytest；
- Frontend 全量 Vitest；
- TypeScript `tsc --noEmit`；
- Next.js production build；
- 与 PDF 定位相关的 Playwright E2E。

## 14. 测试业务数据清理

实现和自动化通过后，先使用现有知识库物理删除链清理跨存储测试业务数据，再重建本地 MySQL schema，使修正后的 Flyway 基线成为实际 schema。两步都完成才视为清理完成。

清理范围：

- MySQL 中的知识库、论文、解析任务、段落、引用、问答、卡片、图谱和删除任务；
- MinIO 中的 PDF 原文件与解析产物；
- Milvus 中对应论文向量；
- 图谱节点、边及孤立实体。

保留：

- 用户账号；
- 用户角色；
- 登录认证所需数据；
- 系统基础配置。

执行前列出待删除知识库、论文数量和所属账号，并记录需要重建的登录账号与角色，不导出密码明文。执行后分别验证 MySQL、MinIO、Milvus 与图谱无残余，再通过正常密码编码路径创建账号并完成登录冒烟。若基础设施未启动或某存储不可验证，不声明清理完成。

## 15. 依赖与文档

依赖变化：

- Frontend 新增并锁定 `pdfjs-dist`；
- AI `requirements.txt` 新增并锁定 PyMuPDF；
- Backend 删除 PDFBox；
- `pyproject.toml` 继续只引用 `requirements.txt`，不重复依赖列表。

同一次变更更新根目录 `SETUP.md`：

- 前端依赖同步；
- PDF Worker 本地加载约束；
- AI 依赖同步；
- PDF Range 与动态高亮的本地验证步骤；
- 删除 PDFBox 安装说明。

## 16. 完成标准

仅在以下条件全部满足后标记功能完成：

1. PyMuPDF 行级位置链路通过自动化测试；
2. PDF.js 连续阅读、文字选择、缩放和旋转可用；
3. 点击引用可精确滚动并逐行高亮；
4. 动态高亮通过真实浏览器缩放、旋转和滚动验收；
5. HTTP Range 与所有权校验通过；
6. Backend、AI、Frontend 全量测试通过；
7. TypeScript 检查和 Next.js production build 通过；
8. 真实 PDF 人工验收通过；
9. 在活动代码、测试和当前 Flyway schema 中搜索确认旧 PDFBox、旧组件、旧 bbox 字段和固定页面尺寸逻辑已清除；仅允许已标记“被本设计取代”的历史决策文档保留相关文字；
10. `SETUP.md` 已同步；
11. 测试业务数据完成跨存储清理，或明确记录尚未执行的外部环境原因；
12. `AGENTS.md` 开发进度在全部测试与验收后更新。

## 17. 风险与缓解

| 风险 | 缓解措施 |
|---|---|
| PyMuPDF 与 PDF.js 坐标系不同 | 解析端统一转换为标准 PDF 用户空间；前端只使用 viewport 转换；为横向页和四种旋转建立固定 fixture |
| 双栏或异常阅读顺序导致段落与行错配 | 使用 PyMuPDF 结构化 block/line/span 层级而非字符宽度估算；加入双栏 fixture；后续 MinerU 改善复杂版面 |
| 100 页以上文档占用大量 Canvas 内存 | 只渲染可见页和相邻页；离屏释放像素与 Text Layer；保留稳定占位尺寸 |
| 200MB PDF 全量下载慢 | Backend 支持单区间 Range，MinIO 按 offset/length 读取，PDF.js 使用 URL 按需请求 |
| PDF.js Worker 与主包版本不一致 | 锁定单一 `pdfjs-dist` 版本并从本地包提供 Worker，不使用 CDN |
| resize/缩放触发并发渲染 | 防抖更新，取消旧 RenderTask，取消异常不显示为错误 |
| 扫描件没有文本层 | 不伪造位置；展示 PDF 和缺少精确定位提示；后续由 MinerU/OCR 优化 |
| 基线 migration 改写导致现有本地库 checksum 失效 | 项目仍在测试期且用户已授权清理业务数据；先走删除链清理外部存储，再重建 schema，并通过正常认证路径重建登录账号 |
