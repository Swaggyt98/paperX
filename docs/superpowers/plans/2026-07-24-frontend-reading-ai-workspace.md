# 前端阅读与 AI 工作区改造实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将 PaperX 前端全盘美化为以 PDF 在线阅读和统一 AI 对话区为中心的科研工作台。

**Architecture:** 本计划先建立全站视觉系统，再在现有 Next.js 前端上新增统一 `/ai-chat` 页面，复用 `QaWorkspace` 完成知识库问答；论文详情页拆成 PDF 预览主区域和右侧 AI 工具栏。为了实现真实在线 PDF 预览，后端补一个受权限保护的 PDF 文件流接口，前端通过带 JWT 的 `fetch` 拉取 Blob，再用 `URL.createObjectURL` 提供给 iframe。

**Tech Stack:** Next.js 15、React 19、TypeScript、Vitest、Testing Library、Java 21、Spring Boot、Spring Security、MinIO、JUnit 5、MockMvc。

## Global Constraints

- 设计依据固定为 `docs/superpowers/specs/2026-07-24-frontend-reading-ai-workspace-design.md`。
- 页面和应用代码统一放置于 `main/` 目录中。
- 前端代码必须放在 `main/frontend/src/` 下，优先复用 `src/app/knowledge-bases`、`src/app/papers`、`src/components/paper`、`src/components/qa`。
- 后端代码必须放在 `main/backend/src/main/java/com/paperx/` 下；PDF 文件流接口属于 `paper` 模块。
- 本阶段不实现 `论文翻译`、`论文精读`、`生成综述`、`提取实验表格` 等工具背后的 AI 或后端逻辑，只保留清晰、稳定的入口和占位状态。
- 本阶段不重构 PDF 解析器、不接入 MinerU 版面定位、不实现 citation bbox 持久化、不开发知识图谱、不开发后台管理系统，也不修改 QA/Agent 核心逻辑。
- 登录后的首屏仍然是工作产品界面，不做营销首页。
- 不新增图标依赖；若需要图标，本阶段使用文字按钮和 CSS 结构表达。
- 前端视觉改造必须是全盘改造，覆盖颜色、方框、面板、按钮、输入区、表格、卡片、导航、文字排版、QA 消息、引用卡片、空状态和响应式布局。
- 前端视觉避免单一蓝色、紫色、米色或深蓝灰主题；色彩以 `Ink #17202A`、`Paper #F7F8F5`、`Surface #FFFFFF`、`Signal #2F6F73`、`Amber #C8832B` 为准。
- 卡片和面板圆角控制在 8px 以内；不做营销式大 hero，不做装饰性大渐变，不做页面大区块层层套卡。
- 实施前必须做一次轻量设计调研，参考 Elicit、Semantic Scholar、Zotero 和 React PDF 开源 viewer 的信息架构、阅读器体验和工具区组织；只借鉴设计模式，不复制闭源产品界面或样式。
- 开源代码或组件只能在 license 明确允许且确有必要时引入；本阶段优先使用原生 iframe PDF 预览和自有 CSS，不默认新增 PDF viewer 依赖。

---

## File Structure

### Backend

- Modify: `main/backend/src/main/java/com/paperx/paper/PaperObjectStorage.java`
  - 增加读取 PDF 原文的接口。
- Modify: `main/backend/src/main/java/com/paperx/paper/MinioPaperObjectStorage.java`
  - 实现 MinIO object 读取。
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperRepository.java`
  - 增加 `findFileAccessById(Long paperId)`，返回 owner、filename、content type、file size、object key。
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperService.java`
  - 增加 `openFile(Long paperId, String username)`，校验 owner 后返回文件流描述。
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperDetailController.java`
  - 增加 `GET /api/v1/papers/{paperId}/file`。
- Modify: `main/backend/src/test/java/com/paperx/paper/PaperApiTest.java`
  - 覆盖文件流成功、403、404。

### Frontend

- Modify: `main/frontend/src/types/index.ts`
  - 补齐 `Paper.knowledgeBaseId`，供论文详情页跳转 AI 对话区。
- Modify: `main/frontend/src/lib/api.ts`
  - 新增 `getPaperFileBlob(paperId: Id): Promise<Blob>`。
- Create: `main/frontend/src/components/paper/PdfPreviewPanel.tsx`
  - 负责拉取 PDF blob、生成 iframe URL、释放 object URL、显示加载/错误状态。
- Create: `main/frontend/src/components/paper/PaperAiToolRail.tsx`
  - 负责右侧 AI 工具按钮和占位状态。
- Create: `main/frontend/src/components/paper/PaperReaderLayout.tsx`
  - 组合论文头部、PDF 预览、引用定位提示和工具栏。
- Modify: `main/frontend/src/app/papers/[id]/page.tsx`
  - 从段落列表页面改成阅读页面。
- Create: `main/frontend/src/components/qa/KnowledgeBaseSelector.tsx`
  - 负责 AI 对话区的知识库选择。
- Create: `main/frontend/src/app/ai-chat/page.tsx`
  - 统一 AI 对话区。
- Modify: `main/frontend/src/app/knowledge-bases/[id]/qa/page.tsx`
  - 兼容旧地址，跳转到 `/ai-chat?kbId={id}`。
- Modify: `main/frontend/src/components/qa/AskEntryPanel.tsx`
  - 链接改为 `/ai-chat?kbId={kbId}`，文案改为 `用这个知识库提问`。
- Modify: `main/frontend/src/components/app/AppShell.tsx`
  - 侧边导航新增 `AI 对话区`。
- Modify: `main/frontend/src/app/knowledge-bases/[id]/page.tsx`
  - 增加轻量统计区并使用新的问答入口文案。
- Modify: `main/frontend/src/app/globals.css`
  - 建立全站视觉 token 和组件样式，覆盖导航、页面容器、上下文栏、面板、按钮、表格、表单、上传区、论文阅读页、AI 对话区选择器、QA 消息和引用卡片。
- Create: `main/frontend/src/tests/frontend-redesign.test.tsx`
  - 覆盖导航、问答入口、论文阅读组件、AI 对话区选择行为。
- Modify: `AGENTS.md`
  - 实现和验证完成后更新开发进度。

---

### Task 1: 后端 PDF 文件流接口

**Files:**
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperObjectStorage.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/MinioPaperObjectStorage.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperRepository.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperService.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperDetailController.java`
- Test: `main/backend/src/test/java/com/paperx/paper/PaperApiTest.java`

**Interfaces:**
- Produces: `GET /api/v1/papers/{paperId}/file`
- Produces: `PaperObjectStorage.open(String objectKey) -> InputStream`
- Produces: `PaperRepository.FileAccess(Long paperId, Long ownerId, String originalFilename, String objectKey, String contentType, Long fileSize)`
- Produces: `PaperService.OpenPaperFile(String filename, String contentType, Long fileSize, InputStream stream)`

- [ ] **Step 1: Write failing backend tests for PDF streaming**

Append these tests to `PaperApiTest`. They intentionally reference APIs that do not exist yet:

```java
@Test
void streamPaperFileReturnsOwnedPdf() throws Exception {
    jdbcTemplate.update(
            """
                    insert into papers
                    (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, created_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                    """,
            4001L,
            3001L,
            1001L,
            "attention.pdf",
            "knowledge-bases/3001/papers/attention.pdf",
            "application/pdf",
            14L,
            "PARSED"
    );
    org.mockito.Mockito.when(paperObjectStorage.open("knowledge-bases/3001/papers/attention.pdf"))
            .thenReturn(new java.io.ByteArrayInputStream("%PDF-1.7 test".getBytes(java.nio.charset.StandardCharsets.UTF_8)));

    mockMvc.perform(get("/api/v1/papers/{paperId}/file", 4001L)
                    .header("Authorization", "Bearer " + login("demo")))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Content-Type", "application/pdf"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Content-Disposition", "inline; filename=\"attention.pdf\""))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().bytes("%PDF-1.7 test".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
}

@Test
void streamPaperFileRejectsOtherUser() throws Exception {
    jdbcTemplate.update(
            "insert into users (id, username, password_hash, status, paid_enabled, created_at) values (?, ?, ?, ?, ?, current_timestamp)",
            1002L,
            "other",
            passwordEncoder.encode("password123"),
            "ENABLED",
            true
    );
    jdbcTemplate.update(
            """
                    insert into papers
                    (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, created_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                    """,
            4002L,
            3001L,
            1002L,
            "private.pdf",
            "private.pdf",
            "application/pdf",
            8L,
            "PARSED"
    );

    mockMvc.perform(get("/api/v1/papers/{paperId}/file", 4002L)
                    .header("Authorization", "Bearer " + login("demo")))
            .andExpect(status().isForbidden());
}
```

- [ ] **Step 2: Run backend tests and verify RED**

Run:

```powershell
cd main/backend
mvn -Dtest=PaperApiTest test
```

Expected: compile failure because `PaperObjectStorage.open` and `/file` endpoint do not exist.

- [ ] **Step 3: Add storage read contract**

Change `PaperObjectStorage` to:

```java
package com.paperx.paper;

import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;

public interface PaperObjectStorage {
    void store(String objectKey, MultipartFile file);

    InputStream open(String objectKey);
}
```

Implement MinIO read in `MinioPaperObjectStorage`:

```java
import io.minio.GetObjectArgs;
import java.io.InputStream;

@Override
public InputStream open(String objectKey) {
    try {
        return minioClient.getObject(GetObjectArgs.builder()
                .bucket(bucket)
                .object(objectKey)
                .build());
    } catch (Exception exception) {
        throw new IllegalStateException("Failed to open paper PDF.", exception);
    }
}
```

- [ ] **Step 4: Add repository file lookup**

Add this method and record to `PaperRepository`:

```java
public Optional<FileAccess> findFileAccessById(Long paperId) {
    return jdbcTemplate.query(
            """
                    select id, owner_id, original_filename, object_key, content_type, file_size
                    from papers
                    where id = ?
                    """,
            (rs, rowNum) -> new FileAccess(
                    rs.getLong("id"),
                    rs.getLong("owner_id"),
                    rs.getString("original_filename"),
                    rs.getString("object_key"),
                    rs.getString("content_type"),
                    rs.getLong("file_size")
            ),
            paperId
    ).stream().findFirst();
}

public record FileAccess(
        Long paperId,
        Long ownerId,
        String originalFilename,
        String objectKey,
        String contentType,
        Long fileSize
) {
}
```

- [ ] **Step 5: Add service and controller endpoint**

Add to `PaperService`:

```java
public OpenPaperFile openFile(Long paperId, String username) {
    UserAccount user = userAccountRepository.findByUsername(username)
            .orElseThrow(() -> new UsernameNotFoundException(username));
    PaperRepository.FileAccess file = paperRepository.findFileAccessById(paperId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Paper not found."));
    if (!file.ownerId().equals(user.id())) {
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Paper forbidden.");
    }
    return new OpenPaperFile(
            file.originalFilename(),
            file.contentType() == null ? "application/pdf" : file.contentType(),
            file.fileSize(),
            paperObjectStorage.open(file.objectKey())
    );
}

public record OpenPaperFile(
        String filename,
        String contentType,
        Long fileSize,
        java.io.InputStream stream
) {
}
```

Add to `PaperDetailController`:

```java
@GetMapping("/{paperId}/file")
org.springframework.http.ResponseEntity<org.springframework.core.io.InputStreamResource> file(
        @PathVariable Long paperId,
        Authentication authentication
) {
    PaperService.OpenPaperFile file = paperService.openFile(paperId, authentication.getName());
    org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
    headers.setContentType(org.springframework.http.MediaType.parseMediaType(file.contentType()));
    headers.setContentDisposition(org.springframework.http.ContentDisposition.inline()
            .filename(file.filename(), java.nio.charset.StandardCharsets.UTF_8)
            .build());
    if (file.fileSize() != null) {
        headers.setContentLength(file.fileSize());
    }
    return new org.springframework.http.ResponseEntity<>(
            new org.springframework.core.io.InputStreamResource(file.stream()),
            headers,
            org.springframework.http.HttpStatus.OK
    );
}
```

- [ ] **Step 6: Run backend PDF tests and verify GREEN**

Run:

```powershell
mvn -Dtest=PaperApiTest test
```

Expected: `PaperApiTest` passes.

- [ ] **Step 7: Commit Task 1**

```powershell
git add main/backend/src/main/java/com/paperx/paper main/backend/src/test/java/com/paperx/paper/PaperApiTest.java
git commit -m "feat: stream paper pdf files"
```

---

### Task 2: 前端 API 契约与 PDF 预览组件

**Files:**
- Modify: `main/frontend/src/types/index.ts`
- Modify: `main/frontend/src/lib/api.ts`
- Create: `main/frontend/src/components/paper/PdfPreviewPanel.tsx`
- Test: `main/frontend/src/tests/frontend-redesign.test.tsx`

**Interfaces:**
- Produces: `apiClient.getPaperFileBlob(paperId: Id): Promise<Blob>`
- Produces: `PdfPreviewPanel({ paperId, filename, targetPageNo }: { paperId: Id; filename: string; targetPageNo?: number | null })`
- Consumes: backend `GET /api/v1/papers/{paperId}/file`

- [ ] **Step 1: Write failing frontend API and PDF preview tests**

Create `main/frontend/src/tests/frontend-redesign.test.tsx`:

```tsx
// @vitest-environment jsdom

import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { PdfPreviewPanel } from "@/components/paper/PdfPreviewPanel";
import { apiClient } from "@/lib/api";
import { setAccessToken, type StorageLike } from "@/lib/auth";

function createMemoryStorage(): StorageLike {
  const values = new Map<string, string>();
  return {
    getItem: (key) => values.get(key) ?? null,
    setItem: (key, value) => values.set(key, value),
    removeItem: (key) => values.delete(key),
  };
}

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

describe("paper PDF preview", () => {
  it("fetches a protected PDF file as a blob with the access token", async () => {
    const storage = createMemoryStorage();
    vi.stubGlobal("window", { localStorage: storage, dispatchEvent: vi.fn() });
    setAccessToken("access-token", storage);
    const fetch = vi.fn(async () => new Response(new Blob(["pdf"], { type: "application/pdf" }), { status: 200 }));
    vi.stubGlobal("fetch", fetch);

    await expect(apiClient.getPaperFileBlob(4001)).resolves.toBeInstanceOf(Blob);
    expect(fetch.mock.calls[0][0]).toBe("/api/v1/papers/4001/file");
    expect(fetch.mock.calls[0][1]?.headers.get("Authorization")).toBe("Bearer access-token");
  });

  it("renders a PDF iframe after creating an object URL", async () => {
    vi.spyOn(apiClient, "getPaperFileBlob").mockResolvedValueOnce(new Blob(["pdf"], { type: "application/pdf" }));
    vi.stubGlobal("URL", {
      createObjectURL: vi.fn(() => "blob:paper-4001"),
      revokeObjectURL: vi.fn(),
    });

    render(<PdfPreviewPanel paperId={4001} filename="attention.pdf" targetPageNo={3} />);

    expect(screen.getByText("正在加载 PDF 预览")).toBeTruthy();
    await waitFor(() => expect(screen.getByTitle("attention.pdf PDF 预览")).toBeTruthy());
    expect(screen.getByTitle("attention.pdf PDF 预览").getAttribute("src")).toBe("blob:paper-4001#page=3");
  });
});
```

- [ ] **Step 2: Run frontend tests and verify RED**

Run:

```powershell
cd main/frontend
npm run test -- --run src/tests/frontend-redesign.test.tsx
```

Expected: compile/import failure because `PdfPreviewPanel` and `apiClient.getPaperFileBlob` do not exist.

- [ ] **Step 3: Extend frontend types and API client**

Update `Paper` in `types/index.ts`:

```ts
export type Paper = {
  id: Id;
  knowledgeBaseId?: Id;
  ownerId?: Id;
  originalFilename: string;
  status: PaperStatus;
  fileSize?: number;
  pageCount?: number;
  createdAt?: string;
  errorCode?: string;
  errorMessage?: string;
};
```

Add this helper near `requestJson` in `api.ts`:

```ts
async function requestBlob(path: string): Promise<Blob> {
  const token = getAccessToken();
  const headers = new Headers();
  if (token) {
    headers.set("Authorization", `Bearer ${token}`);
  }
  const response = await fetch(`${API_BASE_URL}${path}`, { headers });
  if (!response.ok) {
    throw await parseError(response);
  }
  return response.blob();
}
```

Add to `apiClient`:

```ts
getPaperFileBlob(paperId: Id): Promise<Blob> {
  return requestBlob(`/papers/${paperId}/file`);
},
```

- [ ] **Step 4: Implement `PdfPreviewPanel`**

Create `main/frontend/src/components/paper/PdfPreviewPanel.tsx`:

```tsx
"use client";

import { useEffect, useState } from "react";
import { apiClient, ApiClientError } from "@/lib/api";
import type { Id } from "@/types";

type PdfPreviewPanelProps = {
  paperId: Id;
  filename: string;
  targetPageNo?: number | null;
};

export function PdfPreviewPanel({ paperId, filename, targetPageNo }: PdfPreviewPanelProps) {
  const [url, setUrl] = useState<string | null>(null);
  const [errorCode, setErrorCode] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    let objectUrl: string | null = null;
    setUrl(null);
    setErrorCode(null);

    apiClient
      .getPaperFileBlob(paperId)
      .then((blob) => {
        if (cancelled) return;
        objectUrl = URL.createObjectURL(blob);
        setUrl(`${objectUrl}${targetPageNo ? `#page=${targetPageNo}` : ""}`);
      })
      .catch((error) => {
        if (!cancelled) {
          setErrorCode(error instanceof ApiClientError ? error.code : "PDF_PREVIEW_LOAD_FAILED");
        }
      });

    return () => {
      cancelled = true;
      if (objectUrl) {
        URL.revokeObjectURL(objectUrl);
      }
    };
  }, [paperId, targetPageNo]);

  if (errorCode) {
    return (
      <section className="pdf-preview-panel pdf-preview-empty" aria-label="PDF 预览">
        <span className="eyebrow">PDF PREVIEW</span>
        <h2>PDF 预览暂不可用</h2>
        <p className="error-text">{errorCode}</p>
      </section>
    );
  }

  if (!url) {
    return (
      <section className="pdf-preview-panel pdf-preview-empty" aria-label="PDF 预览">
        <span className="eyebrow">PDF PREVIEW</span>
        <h2>正在加载 PDF 预览</h2>
        <p>{filename}</p>
      </section>
    );
  }

  return (
    <section className="pdf-preview-panel" aria-label="PDF 预览">
      <iframe title={`${filename} PDF 预览`} src={url} />
    </section>
  );
}
```

- [ ] **Step 5: Run Task 2 tests and verify GREEN**

Run:

```powershell
npm run test -- --run src/tests/frontend-redesign.test.tsx src/tests/api.test.ts
```

Expected: selected frontend tests pass.

- [ ] **Step 6: Commit Task 2**

```powershell
git add main/frontend/src/types/index.ts main/frontend/src/lib/api.ts main/frontend/src/components/paper/PdfPreviewPanel.tsx main/frontend/src/tests/frontend-redesign.test.tsx
git commit -m "feat: add authenticated pdf preview"
```

---

### Task 3: 论文详情页阅读布局与 AI 工具栏

**Files:**
- Create: `main/frontend/src/components/paper/PaperAiToolRail.tsx`
- Create: `main/frontend/src/components/paper/PaperReaderLayout.tsx`
- Modify: `main/frontend/src/app/papers/[id]/page.tsx`
- Modify: `main/frontend/src/tests/frontend-redesign.test.tsx`

**Interfaces:**
- Consumes: `PaperDetailResponse`
- Consumes: `PdfPreviewPanel`
- Produces: `PaperAiToolRail({ knowledgeBaseId }: { knowledgeBaseId?: Id })`
- Produces: `PaperReaderLayout({ detail, targetPageNo, targetParagraphId }: { detail: PaperDetailResponse; targetPageNo?: number | null; targetParagraphId?: string | null })`

- [ ] **Step 1: Add failing tests for paper reader layout**

Append to `frontend-redesign.test.tsx`:

```tsx
import { PaperReaderLayout } from "@/components/paper/PaperReaderLayout";

const paperDetail = {
  paper: {
    id: 4001,
    knowledgeBaseId: 3001,
    originalFilename: "attention.pdf",
    status: "PARSED" as const,
    pageCount: 12,
    fileSize: 2048,
  },
  paragraphs: [{ id: 7001, pageNo: 3, paragraphIndex: 0, text: "Parsed paragraph should not be primary UI." }],
};

describe("paper reader layout", () => {
  it("renders PDF reading surface and AI tools without the parsed paragraph list", () => {
    vi.spyOn(apiClient, "getPaperFileBlob").mockResolvedValue(new Blob(["pdf"], { type: "application/pdf" }));
    vi.stubGlobal("URL", { createObjectURL: vi.fn(() => "blob:paper"), revokeObjectURL: vi.fn() });

    render(<PaperReaderLayout detail={paperDetail} targetPageNo={3} targetParagraphId="7001" />);

    expect(screen.getByText("attention.pdf")).toBeTruthy();
    expect(screen.getByText("已定位到第 3 页引用位置")).toBeTruthy();
    expect(screen.getByRole("link", { name: "AI问答" }).getAttribute("href")).toBe("/ai-chat?kbId=3001");
    expect(screen.getByRole("button", { name: "论文翻译" })).toBeDisabled();
    expect(screen.queryByText("Parsed paragraph should not be primary UI.")).toBeNull();
  });
});
```

- [ ] **Step 2: Run layout tests and verify RED**

Run:

```powershell
npm run test -- --run src/tests/frontend-redesign.test.tsx
```

Expected: import failure because `PaperReaderLayout` and `PaperAiToolRail` do not exist.

- [ ] **Step 3: Implement AI tool rail**

Create `main/frontend/src/components/paper/PaperAiToolRail.tsx`:

```tsx
import Link from "next/link";
import type { Id } from "@/types";

type PaperAiToolRailProps = {
  knowledgeBaseId?: Id;
};

const reservedTools = ["论文翻译", "论文精读", "生成综述", "提取实验表格", "查看引用位置"];

export function PaperAiToolRail({ knowledgeBaseId }: PaperAiToolRailProps) {
  return (
    <aside className="paper-tool-rail" aria-label="AI 工具">
      <div>
        <span className="eyebrow">AI TOOLS</span>
        <h2>围绕这篇论文工作</h2>
      </div>
      <div className="paper-tool-list">
        {knowledgeBaseId ? (
          <Link className="paper-tool-button paper-tool-primary" href={`/ai-chat?kbId=${knowledgeBaseId}`}>
            AI问答
          </Link>
        ) : (
          <button className="paper-tool-button paper-tool-primary" type="button" disabled>
            AI问答
          </button>
        )}
        {reservedTools.map((tool) => (
          <button className="paper-tool-button" type="button" disabled title="即将开放" key={tool}>
            {tool}
          </button>
        ))}
      </div>
      <p className="meta">工具入口已保留，具体能力将在后续模块接入。</p>
    </aside>
  );
}
```

- [ ] **Step 4: Implement paper reader layout**

Create `main/frontend/src/components/paper/PaperReaderLayout.tsx`:

```tsx
"use client";

import Link from "next/link";
import { PaperStatusBadge } from "@/components/paper/PaperStatusBadge";
import { PdfPreviewPanel } from "@/components/paper/PdfPreviewPanel";
import { PaperAiToolRail } from "@/components/paper/PaperAiToolRail";
import type { PaperDetailResponse } from "@/types";

type PaperReaderLayoutProps = {
  detail: PaperDetailResponse;
  targetPageNo?: number | null;
  targetParagraphId?: string | null;
};

export function PaperReaderLayout({ detail, targetPageNo, targetParagraphId }: PaperReaderLayoutProps) {
  const paper = detail.paper;
  return (
    <div className="paper-reader">
      <section className="paper-reader-header">
        <div>
          <span className="eyebrow">PAPER READER</span>
          <h2>{paper.originalFilename}</h2>
          <p className="meta">
            {paper.pageCount ?? 0} 页 · {detail.paragraphs.length} 段解析记录 · {paper.fileSize ?? 0} B
          </p>
        </div>
        <div className="paper-reader-actions">
          <PaperStatusBadge status={paper.status} />
          {paper.knowledgeBaseId ? (
            <Link className="button button-secondary" href={`/knowledge-bases/${paper.knowledgeBaseId}`}>
              返回知识库
            </Link>
          ) : null}
        </div>
      </section>

      {targetPageNo ? (
        <section className="citation-location-banner">
          已定位到第 {targetPageNo} 页引用位置
          {targetParagraphId ? <span>段落 ID：{targetParagraphId}</span> : null}
        </section>
      ) : null}

      <div className="paper-reader-grid">
        <PdfPreviewPanel paperId={paper.id} filename={paper.originalFilename} targetPageNo={targetPageNo} />
        <PaperAiToolRail knowledgeBaseId={paper.knowledgeBaseId} />
      </div>
    </div>
  );
}
```

- [ ] **Step 5: Replace paper detail page body**

Modify `main/frontend/src/app/papers/[id]/page.tsx`:

```tsx
"use client";

import { useEffect, useState } from "react";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { PaperReaderLayout } from "@/components/paper/PaperReaderLayout";
import { apiClient, ApiClientError } from "@/lib/api";
import { hasAccessToken } from "@/lib/auth";
import type { Id, PaperDetailResponse } from "@/types";

export default function PaperDetailPage() {
  const params = useParams<{ id: string }>();
  const searchParams = useSearchParams();
  const router = useRouter();
  const paperId = params.id as Id;
  const [detail, setDetail] = useState<PaperDetailResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const targetParagraphId = searchParams.get("paragraphId");
  const targetPageNo = searchParams.get("page") ? Number(searchParams.get("page")) : null;

  useEffect(() => {
    if (!hasAccessToken()) {
      router.replace("/login");
      return;
    }
    let cancelled = false;
    apiClient
      .getPaperDetail(paperId)
      .then((response) => {
        if (!cancelled) {
          setDetail(response);
          setErrorCode(null);
        }
      })
      .catch((error) => {
        if (!cancelled) {
          setErrorCode(error instanceof ApiClientError ? error.code : "PAPER_DETAIL_LOAD_FAILED");
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [paperId, router]);

  return (
    <AppShell title="论文详情" eyebrow={`Paper ${paperId}`}>
      {loading ? <p>正在加载论文详情</p> : null}
      {errorCode ? <p className="error-text">加载论文详情失败：{errorCode}</p> : null}
      {detail ? <PaperReaderLayout detail={detail} targetPageNo={targetPageNo} targetParagraphId={targetParagraphId} /> : null}
    </AppShell>
  );
}
```

- [ ] **Step 6: Run Task 3 tests and verify GREEN**

Run:

```powershell
npm run test -- --run src/tests/frontend-redesign.test.tsx
```

Expected: tests pass and the old parsed paragraph list no longer appears in `PaperReaderLayout`.

- [ ] **Step 7: Commit Task 3**

```powershell
git add main/frontend/src/components/paper main/frontend/src/app/papers/[id]/page.tsx main/frontend/src/tests/frontend-redesign.test.tsx
git commit -m "feat: redesign paper reader page"
```

---

### Task 4: 统一 AI 对话区与知识库选择

**Files:**
- Create: `main/frontend/src/components/qa/KnowledgeBaseSelector.tsx`
- Create: `main/frontend/src/app/ai-chat/page.tsx`
- Modify: `main/frontend/src/app/knowledge-bases/[id]/qa/page.tsx`
- Modify: `main/frontend/src/tests/frontend-redesign.test.tsx`

**Interfaces:**
- Produces: `KnowledgeBaseSelector({ knowledgeBases, selectedId, onSelect }: { knowledgeBases: KnowledgeBase[]; selectedId: Id | null; onSelect: (id: Id) => void })`
- Produces: `/ai-chat?kbId={kbId}` unified page behavior
- Consumes: `apiClient.listKnowledgeBases()`
- Consumes: `QaWorkspace({ kbId })`

- [ ] **Step 1: Add failing tests for selector and AI chat page shell**

Append component-level tests to `frontend-redesign.test.tsx`:

```tsx
import { KnowledgeBaseSelector } from "@/components/qa/KnowledgeBaseSelector";

const knowledgeBases = [
  { id: 3001, ownerId: 1001, name: "LLM Papers", researchArea: "NLP", description: "", tags: [], visibility: "PRIVATE", domain: "computer-science" },
  { id: 3002, ownerId: 1001, name: "CV Papers", researchArea: "CV", description: "", tags: [], visibility: "PRIVATE", domain: "computer-science" },
];

describe("knowledge base selector", () => {
  it("shows the selected knowledge base and emits a new selection", () => {
    const onSelect = vi.fn();
    render(<KnowledgeBaseSelector knowledgeBases={knowledgeBases} selectedId={3001} onSelect={onSelect} />);

    fireEvent.change(screen.getByLabelText("选择知识库"), { target: { value: "3002" } });
    expect(onSelect).toHaveBeenCalledWith("3002");
  });

  it("shows an empty state when no knowledge bases exist", () => {
    render(<KnowledgeBaseSelector knowledgeBases={[]} selectedId={null} onSelect={vi.fn()} />);
    expect(screen.getByText("还没有可用于问答的知识库")).toBeTruthy();
    expect(screen.getByRole("link", { name: "去创建知识库" }).getAttribute("href")).toBe("/knowledge-bases");
  });
});
```

If testing the full Next page is too awkward because of `useSearchParams`, keep page behavior covered by extracting the selectable shell into `AiChatWorkspace` in the same `page.tsx` file or a separate `components/qa/AiChatWorkspace.tsx`. Use the same props and assertions:

```tsx
render(<AiChatWorkspace initialKbId="3001" knowledgeBases={knowledgeBases} />);
expect(screen.getByText("LLM Papers")).toBeTruthy();
```

- [ ] **Step 2: Run tests and verify RED**

Run:

```powershell
npm run test -- --run src/tests/frontend-redesign.test.tsx
```

Expected: import failure for `KnowledgeBaseSelector`.

- [ ] **Step 3: Implement `KnowledgeBaseSelector`**

Create `main/frontend/src/components/qa/KnowledgeBaseSelector.tsx`:

```tsx
import Link from "next/link";
import type { Id, KnowledgeBase } from "@/types";

type KnowledgeBaseSelectorProps = {
  knowledgeBases: KnowledgeBase[];
  selectedId: Id | null;
  onSelect: (id: Id) => void;
};

export function KnowledgeBaseSelector({ knowledgeBases, selectedId, onSelect }: KnowledgeBaseSelectorProps) {
  if (knowledgeBases.length === 0) {
    return (
      <section className="ai-chat-empty panel">
        <h2>还没有可用于问答的知识库</h2>
        <p>先创建知识库并上传论文，再进入 AI 对话区。</p>
        <Link className="button" href="/knowledge-bases">去创建知识库</Link>
      </section>
    );
  }

  return (
    <section className="knowledge-selector panel">
      <label htmlFor="ai-chat-kb">选择知识库</label>
      <select
        id="ai-chat-kb"
        className="input"
        value={selectedId === null ? "" : String(selectedId)}
        onChange={(event) => onSelect(event.target.value)}
      >
        <option value="" disabled>请选择知识库</option>
        {knowledgeBases.map((kb) => (
          <option value={String(kb.id)} key={kb.id}>
            {kb.name}
          </option>
        ))}
      </select>
    </section>
  );
}
```

- [ ] **Step 4: Implement unified AI chat page**

Create `main/frontend/src/app/ai-chat/page.tsx`:

```tsx
"use client";

import { useEffect, useMemo, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { KnowledgeBaseSelector } from "@/components/qa/KnowledgeBaseSelector";
import { QaWorkspace } from "@/components/qa/QaWorkspace";
import { apiClient, ApiClientError } from "@/lib/api";
import { hasAccessToken } from "@/lib/auth";
import type { Id, KnowledgeBase } from "@/types";

export default function AiChatPage() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const initialKbId = searchParams.get("kbId");
  const [knowledgeBases, setKnowledgeBases] = useState<KnowledgeBase[]>([]);
  const [selectedKbId, setSelectedKbId] = useState<Id | null>(initialKbId);
  const [loading, setLoading] = useState(true);
  const [errorCode, setErrorCode] = useState<string | null>(null);

  useEffect(() => {
    if (!hasAccessToken()) {
      router.replace("/login");
      return;
    }
    let cancelled = false;
    apiClient
      .listKnowledgeBases()
      .then((response) => {
        if (cancelled) return;
        setKnowledgeBases(response.list);
        const exists = initialKbId && response.list.some((kb) => String(kb.id) === String(initialKbId));
        setSelectedKbId(exists ? initialKbId : null);
        setErrorCode(initialKbId && !exists ? "KB_NOT_FOUND" : null);
      })
      .catch((error) => {
        if (!cancelled) {
          setErrorCode(error instanceof ApiClientError ? error.code : "KB_LIST_LOAD_FAILED");
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [initialKbId, router]);

  const selectedKb = useMemo(
    () => knowledgeBases.find((kb) => String(kb.id) === String(selectedKbId)) ?? null,
    [knowledgeBases, selectedKbId],
  );

  return (
    <AppShell title="AI 对话区" eyebrow="Grounded chat">
      <div className="ai-chat-page">
        {loading ? <p>正在加载知识库</p> : null}
        {errorCode ? <p className="error-text" role="alert">{errorCode === "KB_NOT_FOUND" ? "无法访问该知识库，请重新选择" : errorCode}</p> : null}
        <KnowledgeBaseSelector knowledgeBases={knowledgeBases} selectedId={selectedKbId} onSelect={setSelectedKbId} />
        {selectedKb ? (
          <section className="ai-chat-active">
            <header className="ai-chat-heading">
              <span className="eyebrow">当前知识库</span>
              <h2>{selectedKb.name}</h2>
            </header>
            <QaWorkspace kbId={selectedKb.id} />
          </section>
        ) : knowledgeBases.length > 0 ? (
          <section className="panel ai-chat-empty">
            <h2>选择知识库后开始提问</h2>
            <p>AI 对话区只基于你选中的个人知识库回答。</p>
          </section>
        ) : null}
      </div>
    </AppShell>
  );
}
```

- [ ] **Step 5: Redirect legacy QA route**

Replace `main/frontend/src/app/knowledge-bases/[id]/qa/page.tsx` with:

```tsx
"use client";

import { useEffect } from "react";
import { useParams, useRouter } from "next/navigation";
import type { Id } from "@/types";

export default function KnowledgeBaseQaPage() {
  const params = useParams<{ id: string }>();
  const router = useRouter();
  const kbId = params.id as Id;

  useEffect(() => {
    router.replace(`/ai-chat?kbId=${kbId}`);
  }, [kbId, router]);

  return <p>正在进入 AI 对话区</p>;
}
```

- [ ] **Step 6: Run Task 4 tests and verify GREEN**

Run:

```powershell
npm run test -- --run src/tests/frontend-redesign.test.tsx src/tests/qa-components.test.tsx
```

Expected: selected tests pass; existing `QaWorkspace` tests still pass.

- [ ] **Step 7: Commit Task 4**

```powershell
git add main/frontend/src/components/qa/KnowledgeBaseSelector.tsx main/frontend/src/app/ai-chat/page.tsx main/frontend/src/app/knowledge-bases/[id]/qa/page.tsx main/frontend/src/tests/frontend-redesign.test.tsx
git commit -m "feat: add unified ai chat workspace"
```

---

### Task 5: 全站视觉系统、导航和知识库入口

**Files:**
- Modify: `main/frontend/src/components/app/AppShell.tsx`
- Modify: `main/frontend/src/components/qa/AskEntryPanel.tsx`
- Modify: `main/frontend/src/app/knowledge-bases/[id]/page.tsx`
- Modify: `main/frontend/src/app/globals.css`
- Modify: `main/frontend/src/tests/frontend-redesign.test.tsx`

**Interfaces:**
- Produces: global nav link `AI 对话区 -> /ai-chat`
- Produces: knowledge base CTA `用这个知识库提问 -> /ai-chat?kbId={kbId}`
- Produces: global CSS variables for `--paper`, `--ink`, `--muted`, `--annotation`, `--processing`, `--success`, `--failure`, `--line`, `--surface`, `--surface-raised`, `--focus`
- Produces: refreshed styles for `.app-shell`, `.side-nav`, `.brand`, `.nav-links`, `.context-bar`, `.workspace`, `.panel`, `.button`, `.input`, `.table`, `.kb-card`, `.upload-panel`, `.qa-*`, `.citation-*`
- Produces: `.paper-reader-*`, `.pdf-preview-*`, `.paper-tool-*`, `.ai-chat-*`, `.knowledge-selector` styles

- [ ] **Step 1: Do lightweight design research before coding**

Review these references and write 5-8 short notes in the implementation log or commit message body:

```text
Elicit Library / Search: AI-first research library, paper collection workflows, extraction table density.
Semantic Scholar Product / paper surfaces: paper metadata hierarchy, citation and TLDR affordances.
Zotero PDF Reader docs: reader toolbar, annotations, highlight workflow, note backlinks.
wojtekmaj/react-pdf: MIT React PDF rendering option if native iframe is not enough.
react-pdf-viewer/react-pdf-viewer: feature reference only; do not adopt without license review because commercial license applies.
EmbedPDF React PDF Viewer: reference only; evaluate license and bundle impact before using.
```

Expected design decisions after research:

```text
Keep PaperX as a dense research workbench, not a marketing page.
Make the document preview the largest object on paper detail.
Use a right-side instrument rail for AI tools.
Use tables and cards for scan-heavy content, not decorative cards.
Keep native iframe PDF preview for this implementation unless tests prove it is insufficient.
```

- [ ] **Step 2: Add failing tests for nav and QA entry**

Append tests:

```tsx
import { AppShell } from "@/components/app/AppShell";
import { AskEntryPanel } from "@/components/qa/AskEntryPanel";

describe("navigation and knowledge base QA entry", () => {
  it("shows AI conversation area in the authenticated navigation", () => {
    vi.stubGlobal("window", {
      localStorage: { getItem: () => "token", setItem: vi.fn(), removeItem: vi.fn() },
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
    });
    render(<AppShell title="测试"><p>内容</p></AppShell>);
    expect(screen.getByRole("link", { name: "AI 对话区" }).getAttribute("href")).toBe("/ai-chat");
  });

  it("routes the knowledge-base ask entry into unified AI chat", () => {
    render(<AskEntryPanel kbId={3001} />);
    expect(screen.getByRole("link", { name: "用这个知识库提问" }).getAttribute("href")).toBe("/ai-chat?kbId=3001");
  });
});

describe("global visual system", () => {
  it("defines the global research-workbench visual tokens and component styles", async () => {
    const css = await import("@/app/globals.css?raw");
    const source = css.default as string;
    expect(source).toContain("--paper: #f7f8f5");
    expect(source).toContain("--ink: #17202a");
    expect(source).toContain("--annotation: #2f6f73");
    expect(source).toContain(".context-bar");
    expect(source).toContain(".panel");
    expect(source).toContain(".button-secondary");
    expect(source).toContain(".table th");
    expect(source).toContain(".qa-message-answer");
    expect(source).toContain(".citation-card");
    expect(source).toContain(".paper-reader-grid");
  });
});
```

If `AppShell` test needs Next router mocking, add the local mock at the top of `frontend-redesign.test.tsx`:

```tsx
vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: vi.fn(), push: vi.fn() }),
  useParams: () => ({ id: "4001" }),
  useSearchParams: () => new URLSearchParams(),
}));
```

- [ ] **Step 3: Run tests and verify RED**

Run:

```powershell
npm run test -- --run src/tests/frontend-redesign.test.tsx
```

Expected: nav link and AskEntry href assertions fail.

- [ ] **Step 4: Update AppShell navigation**

Modify the nav block in `AppShell.tsx`:

```tsx
<nav className="nav-links">
  <Link href="/knowledge-bases">研究库</Link>
  <Link href="/ai-chat">AI 对话区</Link>
  <Link href="/papers">论文</Link>
  <Link href="/admin">后台</Link>
</nav>
```

- [ ] **Step 5: Update AskEntryPanel**

Replace `AskEntryPanel.tsx` with:

```tsx
import Link from "next/link";
import type { Id } from "@/types";

export function AskEntryPanel({ kbId }: { kbId: Id }) {
  return (
    <section className="panel ask-entry-panel">
      <span className="eyebrow">AI CHAT</span>
      <h2>询问这个知识库</h2>
      <p>基于当前论文证据提问，查看证据强度并追溯到原始引用。</p>
      <Link className="button" href={`/ai-chat?kbId=${kbId}`}>
        用这个知识库提问
      </Link>
    </section>
  );
}
```

- [ ] **Step 6: Add knowledge base stats and preserve management behavior**

In `main/frontend/src/app/knowledge-bases/[id]/page.tsx`, add:

```tsx
const parsedCount = useMemo(() => papers.filter((paper) => paper.status === "PARSED").length, [papers]);
```

Render before the existing `.grid-two`:

```tsx
<section className="kb-stats-grid" aria-label="知识库统计">
  <div className="kb-stat">
    <span>论文总数</span>
    <strong>{papers.length}</strong>
  </div>
  <div className="kb-stat">
    <span>解析中</span>
    <strong>{processingCount}</strong>
  </div>
  <div className="kb-stat">
    <span>可用于问答</span>
    <strong>{parsedCount}</strong>
  </div>
</section>
```

- [ ] **Step 7: Replace the global visual system CSS**

Update `globals.css` as a full visual-system pass. Keep existing behavioral selectors, but revise the visual treatment for all major surfaces. The final file must include these token and component groups:

```css
:root {
  --paper: #f7f8f5;
  --ink: #17202a;
  --muted: #61717d;
  --annotation: #2f6f73;
  --processing: #c8832b;
  --success: #2f855a;
  --failure: #c53030;
  --line: #d8ded8;
  --surface: #ffffff;
  --surface-raised: #fbfcfa;
  --focus: #79a99c;
  --shadow-soft: 0 14px 34px rgba(23, 32, 42, 0.08);
}

body {
  background:
    linear-gradient(180deg, rgba(47, 111, 115, 0.08), transparent 260px),
    var(--paper);
  color: var(--ink);
}

.app-shell {
  display: grid;
  grid-template-columns: 248px 1fr;
  min-height: 100vh;
}

.side-nav {
  background: #17202a;
  border-right: 1px solid rgba(255, 255, 255, 0.08);
  color: #ffffff;
  padding: 26px 18px;
}

.brand {
  border-bottom: 1px solid rgba(255, 255, 255, 0.14);
  display: block;
  font-size: 22px;
  font-weight: 800;
  margin-bottom: 20px;
  padding-bottom: 18px;
}

.nav-links {
  display: grid;
  gap: 6px;
}

.nav-links a {
  border-radius: 8px;
  color: rgba(255, 255, 255, 0.72);
  padding: 10px 11px;
}

.nav-links a:hover,
.nav-links a:focus-visible {
  background: rgba(255, 255, 255, 0.1);
  color: #ffffff;
  outline: none;
}

.context-bar {
  background: rgba(255, 255, 255, 0.78);
  border-bottom: 1px solid var(--line);
  padding: 22px 34px 18px;
}

.context-bar h1 {
  font-size: 30px;
  line-height: 1.18;
  margin: 5px 0 0;
}

.workspace {
  padding: 28px 34px;
}

.panel,
.kb-card,
.qa-composer,
.table {
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 8px;
}

.panel,
.kb-card,
.qa-composer {
  padding: 18px;
}

.button {
  align-items: center;
  background: var(--annotation);
  border: 1px solid var(--annotation);
  border-radius: 8px;
  color: #ffffff;
  cursor: pointer;
  display: inline-flex;
  font-weight: 800;
  justify-content: center;
  min-height: 40px;
  padding: 8px 14px;
}

.button-secondary {
  background: #ffffff;
  color: var(--annotation);
}

.button-danger {
  background: var(--failure);
  border-color: var(--failure);
}

.input {
  background: #ffffff;
  border: 1px solid var(--line);
  border-radius: 8px;
  color: var(--ink);
  min-height: 40px;
  padding: 8px 10px;
}

.table th {
  background: #edf4f0;
  color: var(--ink);
  font-size: 13px;
}

.table td,
.table th {
  border-bottom: 1px solid var(--line);
  padding: 12px;
  text-align: left;
}

.kb-card {
  box-shadow: var(--shadow-soft);
}

.qa-message {
  border-radius: 8px;
  padding: 16px 18px;
}

.qa-message-answer {
  background: var(--surface);
  border: 1px solid var(--line);
  border-left: 4px solid var(--annotation);
}

.qa-message-user {
  background: #eef3f1;
  margin-left: clamp(20px, 12%, 110px);
}

.citation-card {
  display: grid;
  grid-template-columns: 38px minmax(0, 1fr);
}

.citation-marker {
  align-items: center;
  background: var(--annotation);
  color: #ffffff;
  display: flex;
  font-family: "Courier New", monospace;
  font-size: 12px;
  font-weight: 800;
  height: 28px;
  justify-content: center;
}

.paper-reader {
  display: grid;
  gap: 18px;
}

.paper-reader-header,
.paper-reader-actions,
.ai-chat-heading {
  align-items: center;
  display: flex;
  gap: 14px;
  justify-content: space-between;
}

.paper-reader-header {
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 8px;
  box-shadow: var(--shadow-soft);
  padding: 18px;
}

.paper-reader-header h2 {
  font-size: 24px;
  margin: 4px 0 0;
  overflow-wrap: anywhere;
}

.paper-reader-grid {
  display: grid;
  gap: 18px;
  grid-template-columns: minmax(0, 1fr) 300px;
  align-items: start;
}

.pdf-preview-panel {
  background: #2b3035;
  border: 1px solid var(--line);
  border-radius: 8px;
  min-height: min(76vh, 820px);
  overflow: hidden;
}

.pdf-preview-panel iframe {
  border: 0;
  display: block;
  height: min(76vh, 820px);
  width: 100%;
}

.pdf-preview-empty {
  align-content: center;
  background: var(--surface);
  display: grid;
  justify-items: center;
  padding: 32px;
  text-align: center;
}

.paper-tool-rail {
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 8px;
  display: grid;
  gap: 16px;
  padding: 16px;
  position: sticky;
  top: 18px;
}

.paper-tool-list {
  display: grid;
  gap: 8px;
}

.paper-tool-button {
  background: #f7f8f5;
  border: 1px solid var(--line);
  border-radius: 8px;
  color: var(--ink);
  cursor: pointer;
  font-weight: 700;
  min-height: 42px;
  padding: 10px 12px;
  text-align: left;
}

.paper-tool-primary {
  background: var(--annotation);
  border-color: var(--annotation);
  color: #fff;
}

.citation-location-banner {
  background: #fff8ea;
  border: 1px solid #e4c88f;
  border-left: 4px solid var(--processing);
  border-radius: 8px;
  color: #744912;
  display: flex;
  gap: 12px;
  justify-content: space-between;
  padding: 12px 14px;
}

.kb-stats-grid {
  display: grid;
  gap: 12px;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  margin-bottom: 18px;
}

.kb-stat {
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 8px;
  display: grid;
  gap: 5px;
  padding: 14px;
}

.kb-stat span {
  color: var(--muted);
  font-size: 13px;
}

.kb-stat strong {
  font-size: 24px;
}

.ai-chat-page {
  display: grid;
  gap: 18px;
}

.knowledge-selector {
  align-items: end;
  display: grid;
  gap: 8px;
  grid-template-columns: minmax(220px, 360px);
}

.ai-chat-active {
  display: grid;
  gap: 16px;
}

.ai-chat-empty {
  display: grid;
  gap: 10px;
  justify-items: start;
}

@media (max-width: 920px) {
  .app-shell,
  .paper-reader-grid,
  .kb-stats-grid {
    grid-template-columns: 1fr;
  }

  .side-nav {
    border-bottom: 1px solid rgba(255, 255, 255, 0.08);
    border-right: 0;
  }

  .paper-tool-rail {
    position: static;
  }
}
```

- [ ] **Step 8: Run Task 5 tests and verify GREEN**

Run:

```powershell
npm run test -- --run src/tests/frontend-redesign.test.tsx
```

Expected: selected tests pass, and CSS coverage proves the work is a full visual-system pass rather than a paper-page-only patch.

- [ ] **Step 9: Commit Task 5**

```powershell
git add main/frontend/src/components/app/AppShell.tsx main/frontend/src/components/qa/AskEntryPanel.tsx main/frontend/src/app/knowledge-bases/[id]/page.tsx main/frontend/src/app/globals.css main/frontend/src/tests/frontend-redesign.test.tsx
git commit -m "feat: polish frontend navigation and workbench"
```

---

### Task 6: 回归、构建和进度记录

**Files:**
- Modify: `AGENTS.md`

**Interfaces:**
- Consumes: Tasks 1-5 complete.
- Produces: verified development progress row.

- [ ] **Step 1: Run backend regression for paper module**

Run:

```powershell
cd main/backend
mvn -Dtest=PaperApiTest test
```

Expected: `PaperApiTest` passes.

- [ ] **Step 2: Run frontend unit tests**

Run:

```powershell
cd ../frontend
npm run test -- --run
```

Expected: all Vitest tests pass.

- [ ] **Step 3: Run frontend production build**

Run:

```powershell
npm run build
```

Expected: Next.js production build passes.

- [ ] **Step 4: Manual visual acceptance**

Start the app stack using the project's current local startup method. Verify:

1. Login succeeds.
2. Side navigation contains `AI 对话区`.
3. Side navigation, context bar, page background, panels, cards, buttons, inputs, tables, status badges, QA messages and citation cards share one visual language.
4. Opening a knowledge base shows the stats strip and the page no longer feels like raw scaffolding.
5. Clicking `用这个知识库提问` opens `/ai-chat?kbId={kbId}` and selects that knowledge base.
6. Opening `/ai-chat` directly shows knowledge base selection with polished empty state.
7. Opening a paper detail page shows PDF preview and the AI tool rail.
8. The old right-side parsed paragraph list is not visible on the paper detail page.
9. Clicking `AI问答` on the paper detail page opens `/ai-chat?kbId={paper.knowledgeBaseId}`.
10. At desktop and mobile widths, long filenames, buttons, QA messages and table content do not overlap or overflow their containers.

- [ ] **Step 5: Update AGENTS.md development progress**

Add a row to the `开发进度` table:

```markdown
| 已完成 | 前端阅读与 AI 工作区全盘美化 | 已统一全站颜色、方框、面板、按钮、输入区、表格、卡片、导航、文字排版、QA 消息、引用卡片和响应式布局；论文详情页改为 PDF 在线预览 + AI 工具栏；新增全局 AI 对话区导航，知识库问答入口统一进入 `/ai-chat` 并默认选中来源知识库；保留翻译、精读、综述、实验表格等工具按钮占位。Backend PDF 文件流、前端单测与生产构建已通过。 | `docs/superpowers/specs/2026-07-24-frontend-reading-ai-workspace-design.md`，`docs/superpowers/plans/2026-07-24-frontend-reading-ai-workspace.md`，commit `<implementation-commits>` |
```

If any automated test, build, or manual acceptance step fails, use `实现完成，验收待完成` and record the failing layer precisely.

- [ ] **Step 6: Commit Task 6**

```powershell
git add AGENTS.md
git commit -m "docs: record frontend workspace progress"
```

---

## Self-Review

### Spec Coverage

- 论文详情页以 PDF 预览为主区域：Tasks 1, 2, 3, 5.
- 移除右侧段落文字并改成 AI 工具按钮：Task 3.
- 全局导航新增 `AI 对话区`：Task 5.
- 知识库问答入口进入统一 AI 对话区：Tasks 4, 5.
- AI 对话区支持选择知识库并默认选中来源知识库：Task 4.
- 工具按钮只保留入口，不实现翻译、精读、综述等内容：Task 3.
- 不重构 QA/Agent、图谱、解析器和后台管理：所有任务均未触碰这些模块。
- 全站颜色、方框、文字排版、按钮、表格、表单、QA 消息、引用卡片和响应式约束：Task 5.
- 测试、构建、进度维护：Task 6.

### Placeholder Scan

计划中没有未定内容标记、未定义接口或缺失测试步骤。`即将开放` 是本阶段明确设计的禁用工具状态，不是未完成计划项。

### Type Consistency

- `Paper.knowledgeBaseId` 与后端 `PaperResponse.knowledgeBaseId` 对齐。
- `apiClient.getPaperFileBlob(paperId)` 使用 `/papers/{paperId}/file`，与 Task 1 后端端点一致。
- `PaperReaderLayout` 消费 `PaperDetailResponse`，不要求新增论文详情 API。
- `KnowledgeBaseSelector` 使用现有 `KnowledgeBase` 类型。
- `QaWorkspace` 仍只接收 `{ kbId: Id }`，不改内部 QA 行为。
