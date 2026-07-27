# PaperX 引用定位与 PDF 高亮（v2）实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在不引入 PDF.js 前端栈的前提下，按 `2026-07-27-citation-pdf-highlight-v2-design.md` 实现「点击 QA 引用跳转 PDF 并在 PDF 上叠加 bbox 高亮」，并保留 iframe 整本浏览能力。

**Architecture:** 论文详情页在 `citationBbox.pageNo === pageNumber` 时渲染 `HighlightedPdfPage`（`<img>` + 覆盖 `<div>`）；其他情况保留 `PdfPreviewPanel` 的 `<iframe>` 翻页。Backend 提供 `GET /api/v1/papers/{paperId}/pages/{pageNo}/render`（PDFBox 渲染为 PNG）作为图像源。

**Tech Stack:**
- 前端：Next.js 15 + React 19 + TypeScript + Vitest（沿用 `paperx-frontend` 现有依赖，不引入 PDF.js）
- 后端：Java 21 + Spring Boot 3.4.1 + `org.apache.pdfbox:pdfbox` 3.0.3
- 测试：JUnit 5 + Spring Boot Test + Vitest

---

## Global Constraints

- 不引入 `react-pdf`、`pdfjs-dist` 或其它前端 PDF 渲染库。
- 不修改 `qa_citations` 表结构、`bbox_json` 字段语义。
- Backend `GET /api/v1/papers/{paperId}/pages/{pageNo}/render` 仅本人可访问。
- 前端高亮仅在 `pageNo === citationBbox.pageNo` 时渲染，满足 `CITE-E2E-002`。
- 全程 TDD：先写失败测试，再写最小实现；每任务可独立提交。
- 任何依赖新增/删除/升级，必须同步更新 `SETUP.md`。
- 阶段 2 与阶段 3 顺序由用户在阶段 2 实施计划批准时确认；本计划按「阶段 1 → 阶段 2 → 阶段 3」顺序排列，实际执行可在阶段 1 完成提交后再开始。

---

## 提交策略

每个阶段以独立 commit 提交：

- 阶段 1 commit message：`feat(pdf-citation): add citation bbox visual map (v2)`
- 阶段 2 commit message：`feat(pdf-render): add backend paper page render endpoint`
- 阶段 3 commit message：`feat(pdf-citation): overlay bbox highlight on rendered page`

---

## File Structure

### 新建

- `main/frontend/src/components/citation/CitationMapPanel.tsx`
- `main/frontend/src/components/paper/HighlightedPdfPage.tsx`
- `main/frontend/src/tests/CitationMapPanel.test.tsx`
- `main/frontend/src/tests/HighlightedPdfPage.test.tsx`
- `main/backend/src/main/java/com/paperx/paper/PaperPageRenderer.java`
- `main/backend/src/main/java/com/paperx/paper/PaperPageRenderController.java`
- `main/backend/src/test/java/com/paperx/paper/PaperRenderApiTest.java`

### 修改

- `main/frontend/src/components/citation/CitationCard.tsx`
- `main/frontend/src/components/paper/PaperReaderLayout.tsx`
- `main/frontend/src/components/paper/PdfPreviewPanel.tsx`（阶段 3 保留 iframe，作为整本浏览入口）
- `main/frontend/src/app/papers/[id]/page.tsx`
- `main/frontend/src/lib/api.ts`
- `main/backend/src/main/java/com/paperx/paper/PaperObjectStorage.java`（确认 `getObject` 签名复用）
- `main/backend/src/main/java/com/paperx/paper/PaperRepository.java`（如缺少按状态查询，按阶段 2 Task 1 添加）
- `main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java`
- `main/backend/pom.xml`
- `E:\paperX\SETUP.md`（阶段 2/3 同步更新依赖说明）
- `E:\paperX\AGENTS.md`（阶段 3 同步更新开发进度）

---

## 阶段 1：引用位置可视化（CitationMapPanel）

### Task 1: CitationMapPanel 组件与单元测试

**Files:**
- Create: `main/frontend/src/components/citation/CitationMapPanel.tsx`
- Test: `main/frontend/src/tests/CitationMapPanel.test.tsx`

**Interfaces:**
- Consumes: 无
- Produces:
  - Props:
    ```ts
    type CitationMapItem = {
      paperTitle: string;
      pageNo: number;
      bbox: number[] | null;
    };
    type CitationMapPanelProps = {
      citations: CitationMapItem[];
    };
    ```
- [ ] **Step 1: Write the failing test**

在 `main/frontend/src/tests/CitationMapPanel.test.tsx` 写入：

```tsx
// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { CitationMapPanel } from "@/components/citation/CitationMapPanel";

afterEach(cleanup);

describe("CitationMapPanel", () => {
  it("renders a placeholder for citations without bbox", () => {
    render(
      <CitationMapPanel
        citations={[{ paperTitle: "attention.pdf", pageNo: 3, bbox: null }]}
      />,
    );
    expect(screen.getByTestId("citation-map")).toBeTruthy();
    expect(screen.getByTestId("citation-map-no-bbox")).toBeTruthy();
    expect(screen.queryByTestId("citation-map-frame-0")).toBeNull();
  });

  it("draws a rectangle using normalised bbox coordinates", () => {
    render(
      <CitationMapPanel
        citations={[
          { paperTitle: "attention.pdf", pageNo: 3, bbox: [100, 200, 300, 400] },
        ]}
      />,
    );
    const frame = screen.getByTestId("citation-map-frame-0");
    const rect = screen.getByTestId("citation-map-rect-0");
    expect(frame.getAttribute("style") ?? "").toContain("width: 200px");
    expect(frame.getAttribute("style") ?? "").toContain("height: 260px");
    const style = rect.getAttribute("style") ?? "";
    expect(style).toContain("left:");
    expect(style).toContain("top:");
    expect(style).toContain("width:");
    expect(style).toContain("height:");
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run:
```bash
cd E:\paperX\main\frontend
npx vitest run src/tests/CitationMapPanel.test.tsx
```

Expected: FAIL with `Failed to resolve import "@/components/citation/CitationMapPanel"` 或 `Cannot find module`。

- [ ] **Step 3: Write minimal implementation**

在 `main/frontend/src/components/citation/CitationMapPanel.tsx` 写入：

```tsx
const PAGE_WIDTH_PT = 612;
const PAGE_HEIGHT_PT = 792;
const FRAME_WIDTH_PX = 200;
const FRAME_HEIGHT_PX = 260;

type CitationMapItem = {
  paperTitle: string;
  pageNo: number;
  bbox: number[] | null;
};

type CitationMapPanelProps = {
  citations: CitationMapItem[];
};

export function CitationMapPanel({ citations }: CitationMapPanelProps) {
  if (citations.length === 0) {
    return <p data-testid="citation-map-empty">无引用可视化</p>;
  }
  return (
    <section data-testid="citation-map" aria-label="引用位置可视化" className="citation-map-panel">
      {citations.map((citation, index) => {
        if (!citation.bbox || citation.bbox.length !== 4) {
          return (
            <p key={index} data-testid="citation-map-no-bbox" className="citation-map-empty">
              {citation.paperTitle} 第 {citation.pageNo} 页暂无 bbox
            </p>
          );
        }
        const [x0, y0, x1, y1] = citation.bbox;
        const scaleX = FRAME_WIDTH_PX / PAGE_WIDTH_PT;
        const scaleY = FRAME_HEIGHT_PX / PAGE_HEIGHT_PT;
        const left = x0 * scaleX;
        const top = (PAGE_HEIGHT_PT - y1) * scaleY;
        const width = (x1 - x0) * scaleX;
        const height = (y1 - y0) * scaleY;
        return (
          <figure
            key={index}
            data-testid={`citation-map-frame-${index}`}
            data-citation-index={index}
            className="citation-map-frame"
            style={{ width: `${FRAME_WIDTH_PX}px`, height: `${FRAME_HEIGHT_PX}px` }}
          >
            <div
              data-testid={`citation-map-rect-${index}`}
              className="citation-map-rect"
              style={{
                position: "absolute",
                left: `${left}px`,
                top: `${top}px`,
                width: `${width}px`,
                height: `${height}px`,
              }}
            />
            <figcaption className="citation-map-caption">
              {citation.paperTitle} 第 {citation.pageNo} 页 [{x0}, {y0}, {x1}, {y1}]
            </figcaption>
          </figure>
        );
      })}
    </section>
  );
}
```

- [ ] **Step 4: Run test to verify it passes**

Run:
```bash
cd E:\paperX\main\frontend
npx vitest run src/tests/CitationMapPanel.test.tsx
```

Expected: PASS（2 个测试通过）。

- [ ] **Step 5: Commit**

```bash
cd E:\paperX
git add main/frontend/src/components/citation/CitationMapPanel.tsx main/frontend/src/tests/CitationMapPanel.test.tsx
git commit -m "feat(pdf-citation): add CitationMapPanel scaffold (v2 stage 1)"
```
---

### Task 2: CitationCard 跳转链追加 `citationId`

**Files:**
- Modify: `main/frontend/src/components/citation/CitationCard.tsx`（仅修改跳转链接字符串）
- Modify: `main/frontend/src/tests/qa-components.test.tsx`（仅当已有断言检查 href 时同步更新）

- [ ] **Step 1: Update the failing test**

在 `main/frontend/src/tests/qa-components.test.tsx` 找到引用卡片 href 断言。当前期望为：

```ts
expect(screen.getByRole("link", { name: "查看论文位置" }).getAttribute("href")).toBe(
  "/papers/4001?page=3&paragraphId=7001",
);
```

改为：

```ts
expect(screen.getByRole("link", { name: "查看论文位置" }).getAttribute("href")).toBe(
  "/papers/4001?page=3&paragraphId=7001&citationId=6301",
);
```

- [ ] **Step 2: Run test to verify it fails**

Run:
```bash
cd E:\paperX\main\frontend
npx vitest run src/tests/qa-components.test.tsx
```

Expected: FAIL（href 字符串不匹配）。

- [ ] **Step 3: Update CitationCard href**

在 `main/frontend/src/components/citation/CitationCard.tsx` 找到 `Link href={...}>` 标签，将：

```tsx
<Link href={`/papers/${citation.paperId}?page=${citation.pageNo}&paragraphId=${citation.paragraphId}`}>
```

改为：

```tsx
<Link href={`/papers/${citation.paperId}?page=${citation.pageNo}&paragraphId=${citation.paragraphId}&citationId=${citation.citationId}`}>
```

- [ ] **Step 4: Run test to verify it passes**

Run:
```bash
cd E:\paperX\main\frontend
npx vitest run src/tests/qa-components.test.tsx
```

Expected: PASS。

- [ ] **Step 5: Commit**

```bash
cd E:\paperX
git add main/frontend/src/components/citation/CitationCard.tsx main/frontend/src/tests/qa-components.test.tsx
git commit -m "feat(pdf-citation): append citationId to citation link"
```

---

### Task 3: 前端回归与阶段 1 提交

- [ ] **Step 1: Run full frontend test suite**

Run:
```bash
cd E:\paperX\main\frontend
npx vitest run
```

Expected: 所有测试通过；若出现 0 失败即为绿。

- [ ] **Step 2: Manual smoke**

使用以下命令（如 dev 服务未启动则启动 `main/start-all.ps1`），打开任一问答页，点击引用卡片，确认：
- 跳转链末尾追加 `&citationId=…`；
- `PaperReaderLayout` 仍按 iframe 翻页，行为与阶段 1 之前一致（高亮组件未启用）。

阶段 1 结束。

---

## 阶段 2：Backend 按页渲染（PDFBox）

### Task 4: PDFBox 兼容性调研

- [ ] **Step 1: 检查现有 `pom.xml` 是否已有 `pdfbox`**

Run:
```bash
cd E:\paperX\main\backend
findstr /i pdfbox pom.xml
```

Expected: 输出为空（不存在）。若已存在，记录版本后跳到 Task 5。

- [ ] **Step 2: 添加 `pdfbox` 依赖到 `pom.xml`**

在 `pom.xml` 的 `<dependencies>` 块末尾追加：

```xml
<dependency>
    <groupId>org.apache.pdfbox</groupId>
    <artifactId>pdfbox</artifactId>
    <version>3.0.3</version>
</dependency>
```

- [ ] **Step 3: 验证依赖解析**

Run:
```bash
cd E:\paperX\main\backend
mvn -q -DskipTests compile
```

Expected: BUILD SUCCESS。如出现 reflective access 警告，先记录，后续 Task 8 一并处理。

- [ ] **Step 4: 若 3.0.3 与 Java 21 不兼容，回退 2.0.x**

修改 `pom.xml` 版本为 `2.0.30`；重新运行 Step 3；若仍失败，按实际错误信息处理（记录到 Task 8 的风险记录）。

- [ ] **Step 5: Commit pom.xml**

```bash
cd E:\paperX
git add main/backend/pom.xml
git commit -m "build(pdf-render): add pdfbox dependency"
```
---

### Task 5: PaperPageRenderer 服务

**Files:**
- Create: `main/backend/src/main/java/com/paperx/paper/PaperPageRenderer.java`
- Create: `main/backend/src/test/java/com/paperx/paper/PaperPageRendererTest.java`
- Create: `main/backend/src/test/resources/pdfs/sample.pdf`

**Interfaces:**
- Consumes:
  - `PaperObjectStorage.getObject(String objectKey) -> InputStream`（或 byte[]；确认现有方法）
  - `PaperRepository.findOwnedPaper(Long paperId, Long userId) -> Paper` 或等效只读方法
- Produces:
  - `byte[] render(Long paperId, Long userId, int pageNo, int widthPx)`
  - 异常：`PaperNotRenderableException`（HTTP 415）、`PaperPageNotFoundException`（HTTP 404）、`PaperRenderFailedException`（HTTP 502）、`PaperRenderInvalidWidthException`（HTTP 400）

- [ ] **Step 1: 准备 fixture PDF**

在 `main/backend/src/test/resources/pdfs/sample.pdf` 放置任意已知页数（如 2 页）的小型 PDF。

- [ ] **Step 2: 写失败测试**

在 `main/backend/src/test/java/com/paperx/paper/PaperPageRendererTest.java` 写入：

```java
package com.paperx.paper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.Test;

class PaperPageRendererTest {

    @Test
    void rendersFirstPageAsPng() throws Exception {
        try (PDDocument document = Loader.loadPDF(new java.io.File("src/test/resources/pdfs/sample.pdf"))) {
            assertThat(document.getNumberOfPages()).isGreaterThanOrEqualTo(1);
        }
        PaperPageRenderer renderer = new PaperPageRenderer(null, null);
        byte[] png = renderer.render(1L, 1L, 1, 1200);
        assertThat(png).isNotEmpty();
        assertThat(png[0]).isEqualTo((byte) 0x89);
        assertThat(png[1]).isEqualTo((byte) 0x50);
        assertThat(png[2]).isEqualTo((byte) 0x4E);
        assertThat(png[3]).isEqualTo((byte) 0x47);
    }

    @Test
    void rejectsPageOutOfRange() {
        PaperPageRenderer renderer = new PaperPageRenderer(null, null);
        assertThatThrownBy(() -> renderer.render(1L, 1L, 99, 1200))
                .isInstanceOf(PaperPageNotFoundException.class);
    }
}
```

- [ ] **Step 3: Run test to verify it fails**

Run:
```bash
cd E:\paperX\main\backend
mvn -Dtest=PaperPageRendererTest test
```

Expected: 编译失败或找不到类。

- [ ] **Step 4: 实现 `PaperPageRenderer`**

在 `main/backend/src/main/java/com/paperx/paper/PaperPageRenderer.java` 写入：

```java
package com.paperx.paper;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class PaperPageRenderer {

    private static final int MAX_CACHE_ENTRIES = 64;

    private final PaperObjectStorage objectStorage;
    private final PaperRepository repository;
    private final Map<CacheKey, byte[]> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(MAX_CACHE_ENTRIES, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<CacheKey, byte[]> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            });

    @Autowired
    public PaperPageRenderer(PaperObjectStorage objectStorage, PaperRepository repository) {
        this.objectStorage = objectStorage;
        this.repository = repository;
    }

    public byte[] render(Long paperId, Long userId, int pageNo, int widthPx) {
        if (widthPx < 400 || widthPx > 2400) {
            throw new PaperRenderInvalidWidthException(widthPx);
        }
        Paper paper = repository.findOwnedPaper(paperId, userId)
                .orElseThrow(PaperNotRenderableException::new);
        if (!"PARSED".equals(paper.status())) {
            throw new PaperNotRenderableException();
        }
        CacheKey key = new CacheKey(paperId, pageNo, widthPx);
        byte[] cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        byte[] png = renderInternal(paper, pageNo, widthPx);
        cache.put(key, png);
        return png;
    }

    private byte[] renderInternal(Paper paper, int pageNo, int widthPx) {
        try (InputStream stream = objectStorage.getObject(paper.objectKey())) {
            byte[] pdfBytes = stream.readAllBytes();
            try (PDDocument document = Loader.loadPDF(pdfBytes)) {
                if (pageNo < 1 || pageNo > document.getNumberOfPages()) {
                    throw new PaperPageNotFoundException(pageNo, document.getNumberOfPages());
                }
                float scale = Math.max(1f, widthPx / document.getPage(0).getMediaBox().getWidth());
                PDFRenderer renderer = new PDFRenderer(document);
                BufferedImage image = renderer.renderImage(pageNo - 1, scale);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                ImageIO.write(image, "png", out);
                return out.toByteArray();
            }
        } catch (IOException ex) {
            throw new PaperRenderFailedException(ex);
        }
    }

    private record CacheKey(Long paperId, int pageNo, int widthPx) {}

    public static final class PaperNotRenderableException extends RuntimeException {
        public PaperNotRenderableException() { super("paper not renderable"); }
    }

    public static final class PaperPageNotFoundException extends RuntimeException {
        public PaperPageNotFoundException(int pageNo, int total) {
            super("page " + pageNo + " out of range (1.." + total + ")");
        }
    }

    public static final class PaperRenderFailedException extends RuntimeException {
        public PaperRenderFailedException(Throwable cause) { super(cause); }
    }

    public static final class PaperRenderInvalidWidthException extends RuntimeException {
        public PaperRenderInvalidWidthException(int widthPx) {
            super("width must be within [400, 2400] but was " + widthPx);
        }
    }
}
```

`Paper` record 必须包含 `status()`、`objectKey()`，否则按 Task 5 同步补字段并记录 commit。

- [ ] **Step 5: Run test to verify it passes**

Run:
```bash
cd E:\paperX\main\backend
mvn -Dtest=PaperPageRendererTest test
```

Expected: PASS（2 个测试通过）。若 `PaperObjectStorage` 或 `PaperRepository` 现有签名不一致，按实际报错调整构造函数与字段访问，不要新增未声明的依赖。

- [ ] **Step 6: Commit**

```bash
cd E:\paperX
git add main/backend/src/main/java/com/paperx/paper/PaperPageRenderer.java main/backend/src/test/java/com/paperx/paper/PaperPageRendererTest.java main/backend/src/test/resources/pdfs/sample.pdf
git commit -m "feat(pdf-render): add PaperPageRenderer with LRU cache"
```
---

### Task 6: PaperPageRenderController 与端到端测试

**Files:**
- Create: `main/backend/src/main/java/com/paperx/paper/PaperPageRenderController.java`
- Create: `main/backend/src/test/java/com/paperx/paper/PaperRenderApiTest.java`
- Modify: `main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java`（增加异常映射）

- [ ] **Step 1: 写失败测试**

在 `main/backend/src/test/java/com/paperx/paper/PaperRenderApiTest.java` 写入：

```java
package com.paperx.paper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperRenderApiTest {

    @Autowired MockMvc mockMvc;
    @MockBean PaperPageRenderer renderer;

    @Test
    @WithMockUser(username = "demo")
    void returnsPngForOwnedPaper() throws Exception {
        byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A};
        org.mockito.BDDMockito.given(renderer.render(
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt())).willReturn(png);

        mockMvc.perform(get("/api/v1/papers/{paperId}/pages/{pageNo}/render", 4001L, 1)
                        .param("width", "1200"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(png));
    }

    @Test
    @WithMockUser(username = "demo")
    void returnsBadRequestForInvalidWidth() throws Exception {
        mockMvc.perform(get("/api/v1/papers/{paperId}/pages/{pageNo}/render", 4001L, 1)
                        .param("width", "10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAPER_RENDER_INVALID_WIDTH"));
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run:
```bash
cd E:\paperX\main\backend
mvn -Dtest=PaperRenderApiTest test
```

Expected: FAIL（404 找不到端点）。

- [ ] **Step 3: 实现控制器**

在 `main/backend/src/main/java/com/paperx/paper/PaperPageRenderController.java` 写入：

```java
package com.paperx.paper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/papers/{paperId}")
public class PaperPageRenderController {

    private final PaperPageRenderer renderer;
    private final PaperRepository repository;

    @Autowired
    public PaperPageRenderController(PaperPageRenderer renderer, PaperRepository repository) {
        this.renderer = renderer;
        this.repository = repository;
    }

    @GetMapping(path = "/pages/{pageNo}/render", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> render(
            @PathVariable Long paperId,
            @PathVariable int pageNo,
            @RequestParam(defaultValue = "1200") int width,
            Authentication authentication) {
        Long userId = repository.requireOwnedUserId(authentication.getName());
        byte[] png = renderer.render(paperId, userId, pageNo, width);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .body(png);
    }
}
```

- [ ] **Step 4: 在 `GlobalExceptionHandler` 增加映射**

在 `main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java` 的 `@ExceptionHandler` 方法列表中新增：

```java
@ExceptionHandler(PaperPageRenderer.PaperNotRenderableException.class)
public ResponseEntity<ApiError> handleNotRenderable(PaperPageRenderer.PaperNotRenderableException ex) {
    return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
            .body(new ApiError("PAPER_NOT_RENDERABLE", "Paper cannot be rendered"));
}

@ExceptionHandler(PaperPageRenderer.PaperPageNotFoundException.class)
public ResponseEntity<ApiError> handlePageNotFound(PaperPageRenderer.PaperPageNotFoundException ex) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(new ApiError("PAPER_PAGE_NOT_FOUND", ex.getMessage()));
}

@ExceptionHandler(PaperPageRenderer.PaperRenderFailedException.class)
public ResponseEntity<ApiError> handleRenderFailed(PaperPageRenderer.PaperRenderFailedException ex) {
    return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
            .body(new ApiError("PAPER_RENDER_FAILED", "PDF render failed"));
}

@ExceptionHandler(PaperPageRenderer.PaperRenderInvalidWidthException.class)
public ResponseEntity<ApiError> handleInvalidWidth(PaperPageRenderer.PaperRenderInvalidWidthException ex) {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(new ApiError("PAPER_RENDER_INVALID_WIDTH", ex.getMessage()));
}
```

如 `ApiError` 与现有结构不一致，按实际类名调整。

- [ ] **Step 5: Run test to verify it passes**

Run:
```bash
cd E:\paperX\main\backend
mvn -Dtest=PaperRenderApiTest test
```

Expected: PASS（2 个测试通过）。

- [ ] **Step 6: Commit**

```bash
cd E:\paperX
git add main/backend/src/main/java/com/paperx/paper/PaperPageRenderController.java main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java main/backend/src/test/java/com/paperx/paper/PaperRenderApiTest.java
git commit -m "feat(pdf-render): expose /pages/{pageNo}/render endpoint"
```

---

### Task 7: `SETUP.md` 同步 PDFBox 依赖说明

**Files:**
- Modify: `E:\paperX\SETUP.md`

- [ ] **Step 1: 编辑 `SETUP.md`**

在「前端依赖」段落之下增加：

```
- `org.apache.pdfbox:pdfbox:3.0.3`（阶段 2 引入；若 3.x 与 Java 21 不兼容，回退 `2.0.x`）：论文按页渲染为 PNG，供前端叠加高亮。Mac/Linux/Windows 三端通过 Maven Central 自动下载，无需额外源。
```

- [ ] **Step 2: Commit**

```bash
cd E:\paperX
git add SETUP.md
git commit -m "docs(setup): document pdfbox dependency for page render"
```

阶段 2 结束。
---

## 阶段 3：前端叠加高亮（HighlightedPdfPage）

### Task 8: HighlightedPdfPage 组件与单元测试

**Files:**
- Create: `main/frontend/src/components/paper/HighlightedPdfPage.tsx`
- Create: `main/frontend/src/tests/HighlightedPdfPage.test.tsx`
- Modify: `main/frontend/src/lib/api.ts`（新增 `getPaperPageRender`）

**Interfaces:**
- Consumes:
  - `apiClient.getPaperPageRender(paperId, pageNumber, width)`（本任务 Step 3 新增）
- Produces:
  - Props:
    ```ts
    type BboxHighlight = { pageNo: number; bbox: number[] };
    type HighlightedPdfPageProps = {
      paperId: Id;
      pageNumber: number;
      bboxes: BboxHighlight[];
      width?: number;
      className?: string;
    };
    ```

- [ ] **Step 1: 写失败测试**

在 `main/frontend/src/tests/HighlightedPdfPage.test.tsx` 写入：

```tsx
// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { apiClient } from "@/lib/api";
import { HighlightedPdfPage } from "@/components/paper/HighlightedPdfPage";

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("HighlightedPdfPage", () => {
  it("requests the rendered page and renders an image", async () => {
    const blob = new Blob([new Uint8Array([0x89, 0x50, 0x4e, 0x47])], { type: "image/png" });
    vi.spyOn(apiClient, "getPaperPageRender").mockResolvedValueOnce(blob);
    vi.spyOn(URL, "createObjectURL").mockReturnValueOnce("blob:test-page");

    render(
      <HighlightedPdfPage
        paperId={4001}
        pageNumber={3}
        bboxes={[{ pageNo: 3, bbox: [100, 200, 300, 400] }]}
      />,
    );

    await waitFor(() => expect(screen.getByAltText("第 3 页 PDF 渲染")).toBeTruthy());
    expect(apiClient.getPaperPageRender).toHaveBeenCalledWith(4001, 3, 1200);
  });

  it("filters highlights to the current page only", async () => {
    const blob = new Blob([new Uint8Array([0x89, 0x50, 0x4e, 0x47])], { type: "image/png" });
    vi.spyOn(apiClient, "getPaperPageRender").mockResolvedValueOnce(blob);
    vi.spyOn(URL, "createObjectURL").mockReturnValueOnce("blob:test-page-2");

    render(
      <HighlightedPdfPage
        paperId={4001}
        pageNumber={2}
        bboxes={[{ pageNo: 3, bbox: [100, 200, 300, 400] }]}
      />,
    );

    await waitFor(() => expect(screen.getByAltText("第 2 页 PDF 渲染")).toBeTruthy());
    expect(screen.queryByTestId("pdf-highlight")).toBeNull();
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run:
```bash
cd E:\paperX\main\frontend
npx vitest run src/tests/HighlightedPdfPage.test.tsx
```

Expected: FAIL（找不到 `HighlightedPdfPage` 或 `getPaperPageRender`）。

- [ ] **Step 3: 在 `apiClient` 增加 `getPaperPageRender`**

在 `main/frontend/src/lib/api.ts` 找到现有 `getPaperFileBlob` 实现，复用 fetch + auth 头模式，新增：

```ts
async getPaperPageRender(paperId: Id, pageNumber: number, width: number): Promise<Blob> {
  const path = `/papers/${paperId}/pages/${pageNumber}/render?width=${width}`;
  return requestBlob(path);
}
```

若 `requestBlob` 私有，导出或将逻辑内联。

- [ ] **Step 4: 实现 `HighlightedPdfPage`**

在 `main/frontend/src/components/paper/HighlightedPdfPage.tsx` 写入：

```tsx
"use client";

import { useEffect, useMemo, useState } from "react";
import { apiClient } from "@/lib/api";
import type { Id } from "@/types";

const PAGE_WIDTH_PT = 612;
const PAGE_HEIGHT_PT = 792;

export type BboxHighlight = { pageNo: number; bbox: number[] };

export type HighlightedPdfPageProps = {
  paperId: Id;
  pageNumber: number;
  bboxes: BboxHighlight[];
  width?: number;
  className?: string;
};

export function HighlightedPdfPage({
  paperId,
  pageNumber,
  bboxes,
  width = 1200,
  className,
}: HighlightedPdfPageProps) {
  const [imageUrl, setImageUrl] = useState<string | null>(null);
  const [errorCode, setErrorCode] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    let url: string | null = null;
    apiClient
      .getPaperPageRender(paperId, pageNumber, width)
      .then((blob) => {
        if (cancelled) return;
        url = URL.createObjectURL(blob);
        setImageUrl(url);
        setErrorCode(null);
      })
      .catch((error) => {
        if (!cancelled) setErrorCode(error instanceof Error ? error.message : "PAPER_RENDER_FAILED");
      });
    return () => {
      cancelled = true;
      if (url) URL.revokeObjectURL(url);
    };
  }, [paperId, pageNumber, width]);

  const currentBboxes = useMemo(
    () => bboxes.filter(({ pageNo, bbox }) => pageNo === pageNumber && bbox.length === 4),
    [bboxes, pageNumber],
  );

  if (errorCode) {
    return <p className="error-text">PDF 渲染失败：{errorCode}</p>;
  }

  return (
    <div className={`highlighted-pdf-page ${className ?? ""}`.trim()}>
      {imageUrl ? (
        <div className="highlighted-pdf-canvas">
          <img alt={`第 ${pageNumber} 页 PDF 渲染`} src={imageUrl} width={width} />
          <div className="highlight-overlay" data-testid="pdf-highlight-overlay">
            {currentBboxes.map((highlight, index) => {
              const [x0, y0, x1, y1] = highlight.bbox;
              const left = (x0 / PAGE_WIDTH_PT) * 100;
              const top = ((PAGE_HEIGHT_PT - y1) / PAGE_HEIGHT_PT) * 100;
              const widthPct = ((x1 - x0) / PAGE_WIDTH_PT) * 100;
              const heightPct = ((y1 - y0) / PAGE_HEIGHT_PT) * 100;
              return (
                <div
                  key={`${highlight.bbox.join("-")}-${index}`}
                  data-testid="pdf-highlight"
                  className="pdf-highlight"
                  style={{
                    left: `${left}%`,
                    top: `${top}%`,
                    width: `${widthPct}%`,
                    height: `${heightPct}%`,
                  }}
                />
              );
            })}
          </div>
        </div>
      ) : (
        <p>正在加载 PDF 渲染…</p>
      )}
    </div>
  );
}
```

- [ ] **Step 5: Run test to verify it passes**

Run:
```bash
cd E:\paperX\main\frontend
npx vitest run src/tests/HighlightedPdfPage.test.tsx
```

Expected: PASS（2 个测试通过）。

- [ ] **Step 6: Commit**

```bash
cd E:\paperX
git add main/frontend/src/components/paper/HighlightedPdfPage.tsx main/frontend/src/tests/HighlightedPdfPage.test.tsx main/frontend/src/lib/api.ts
git commit -m "feat(pdf-citation): add HighlightedPdfPage overlay (v2 stage 3)"
```
---

### Task 9: PaperReaderLayout 接入 HighlightedPdfPage

**Files:**
- Modify: `main/frontend/src/components/paper/PaperReaderLayout.tsx`

- [ ] **Step 1: 修改组件签名**

将 `PaperReaderLayoutProps` 改为：

```ts
type PaperReaderLayoutProps = {
  detail: PaperDetailResponse;
  targetPageNo?: number | null;
  targetParagraphId?: string | null;
  citationBbox?: { pageNo: number; bbox: number[] } | null;
};
```

引入 `HighlightedPdfPage`，当 `citationBbox` 存在且 `targetPageNo === citationBbox.pageNo` 时渲染该组件；其他情况回退到 `PdfPreviewPanel`。

`PaperReaderLayout` JSX 主体调整（仅描述逻辑，不替换现有内容）：

```tsx
{citationBbox && targetPageNo === citationBbox.pageNo ? (
  <HighlightedPdfPage
    paperId={paper.id}
    pageNumber={targetPageNo}
    bboxes={[citationBbox]}
  />
) : (
  <PdfPreviewPanel paperId={paper.id} filename={paper.originalFilename} targetPageNo={targetPageNo} />
)}
```

- [ ] **Step 2: 确认全局测试**

Run:
```bash
cd E:\paperX\main\frontend
npx vitest run
```

Expected: 所有测试通过（无新增失败）。

- [ ] **Step 3: Commit**

```bash
cd E:\paperX
git add main/frontend/src/components/paper/PaperReaderLayout.tsx
git commit -m "feat(pdf-citation): switch reader to HighlightedPdfPage when bbox matches"
```

---

### Task 10: 论文详情页加载 citationId 并传递 citationBbox

**Files:**
- Modify: `main/frontend/src/app/papers/[id]/page.tsx`

- [ ] **Step 1: 修改页面逻辑**

读取 `searchParams.citationId`；若存在则并行调用 `apiClient.getCitation(citationId)`。当返回的引用归属当前 `paperId` 时，构造 `citationBbox = { pageNo, bbox }` 传给 `PaperReaderLayout`；否则忽略。

- [ ] **Step 2: 全量回归**

Run:
```bash
cd E:\paperX\main\frontend
npx vitest run
```

Expected: 0 failures。

- [ ] **Step 3: Commit**

```bash
cd E:\paperX
git add main/frontend/src/app/papers/[id]/page.tsx
git commit -m "feat(pdf-citation): load citation bbox for paper page"
```

---

### Task 11: `AGENTS.md` 同步阶段 3 进度

- [ ] **Step 1: 更新开发进度表**

在 `E:\paperX\AGENTS.md` 的开发进度表内，将「PDF 引用定位与高亮」一行更新为：

| 状态 | 功能 | 当前进度 | 相关记录 |
|---|---|---|---|
| 实施中（阶段 3 已落地，待人工验收） | PDF 引用定位与高亮（v2） | 已实现阶段 1 `CitationMapPanel`、阶段 2 Backend `PaperPageRenderController` + PDFBox 渲染、阶段 3 `HighlightedPdfPage` 叠加 bbox 高亮。前端 `npx vitest run` 通过；Backend `mvn test` 通过。本轮待人工验收 `CITE-E2E-001/002`。 | `docs/superpowers/specs/2026-07-27-citation-pdf-highlight-v2-design.md`、`docs/superpowers/plans/2026-07-27-citation-pdf-highlight-v2.md` |

- [ ] **Step 2: Commit**

```bash
cd E:\paperX
git add AGENTS.md
git commit -m "docs(pdf-citation): record stage 3 progress"
```

阶段 3 结束。

---

## 全量验证

- [ ] **Step 1: 全量前端测试**

Run:
```bash
cd E:\paperX\main\frontend
npx vitest run
```

Expected: 0 failures。

- [ ] **Step 2: 全量 Backend 测试**

Run:
```bash
cd E:\paperX\main\backend
mvn test
```

Expected: BUILD SUCCESS，所有测试通过。

- [ ] **Step 3: 人工端到端验收**

启动 `main\start-all.ps1`，确认：

- QA 问答页点击引用卡片，跳转到 `/papers/{paperId}?page={pageNo}&paragraphId={paragraphId}&citationId={citationId}`；
- 论文详情页 PDF 上叠加 bbox 半透明矩形；
- 翻到下一页高亮消失，翻回高亮重新出现；
- 直接访问不存在 `citationId` 或其它论文的 `citationId` 不报错也不显示高亮。