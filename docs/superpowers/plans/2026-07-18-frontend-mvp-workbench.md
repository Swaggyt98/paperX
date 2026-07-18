# PaperX 前端 MVP 研究工作台 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 实现 PaperX 前端 MVP 主链路：登录、我的研究库、创建知识库、知识库工作台、PDF 上传与解析状态展示。

**Architecture:** 使用 Next.js App Router 和少量 client components 完成当前后端已支持的前端闭环。API client 集中在 `src/lib/api.ts`，认证 token 管理集中在 `src/lib/auth.ts`，页面组件按 `auth`、`knowledge-base`、`paper`、`qa` 拆分。E2E 用 Playwright route mock 后端 API，单元测试优先覆盖纯函数，避免为 Vitest 增加 `jsdom` 依赖。

**Tech Stack:** Next.js 15、React 19、TypeScript 5.7、Vitest、Playwright。

## Global Constraints

- 前端代码必须放在 `main/frontend`。
- 前端技术栈固定为 Next.js、React、TypeScript。
- 前端目录遵守 `main/frontend/src/app`、`src/components`、`src/lib`、`src/types`、`src/tests`。
- 第一版认证成功后进入 `/knowledge-bases`。
- 第一版不实现完整论文详情、PDF 高亮、QA 回答渲染、引用展开、图谱可视化、后台管理流程和 WebSocket。
- API client 第一版只封装：`login`、`listKnowledgeBases`、`createKnowledgeBase`、`listPapers`、`uploadPaper`。
- UI 使用中文产品文案，错误提示保留后端稳定错误码。
- 上传流程必须前端拦截非 PDF，并要求版权确认。

---

## File Structure

- `main/frontend/src/types/index.ts`：集中定义后端契约相关类型。
- `main/frontend/src/lib/auth.ts`：浏览器端 token 存取与认证状态判断。
- `main/frontend/src/lib/api.ts`：fetch 封装和当前后端 API 函数。
- `main/frontend/package.json`：保留现有脚本，并让 `npm run build` 通过本地 shim 调用 Next build。
- `main/frontend/scripts/readlink-eisdir-shim.cjs`：兼容当前 Windows/Node 环境中普通文件 `readlink` 返回 `EISDIR` 的问题。
- `main/frontend/src/app/globals.css`：PaperX 视觉 token、应用壳、表单、列表、状态徽标样式。
- `main/frontend/src/app/layout.tsx`：引入全局样式，设置中文页面元信息。
- `main/frontend/next-env.d.ts`：Next 类型声明文件。
- `main/frontend/tsconfig.json`：保留项目严格 TypeScript 设置，并接受 Next 自动追加的类型插件和 `.next/types/**/*.ts`。
- `main/frontend/src/app/page.tsx`：根路径重定向到 `/knowledge-bases`。
- `main/frontend/src/app/dashboard/page.tsx`：重定向到 `/knowledge-bases`。
- `main/frontend/src/components/app/AppShell.tsx`：已登录页面通用壳。
- `main/frontend/src/components/auth/LoginForm.tsx`：登录表单与错误显示。
- `main/frontend/src/app/login/page.tsx`：登录页。
- `main/frontend/src/components/knowledge-base/KnowledgeBaseList.tsx`：知识库列表。
- `main/frontend/src/components/knowledge-base/KnowledgeBaseCreateDialog.tsx`：创建知识库表单。
- `main/frontend/src/components/knowledge-base/KnowledgeBaseSummary.tsx`：知识库摘要。
- `main/frontend/src/app/knowledge-bases/page.tsx`：我的研究库页面。
- `main/frontend/src/lib/upload-validation.ts`：PDF 文件校验纯函数。
- `main/frontend/src/components/paper/PaperStatusBadge.tsx`：解析状态徽标。
- `main/frontend/src/components/paper/PaperList.tsx`：论文列表。
- `main/frontend/src/components/paper/PaperUploadPanel.tsx`：上传 PDF 表单。
- `main/frontend/src/components/qa/AskEntryPanel.tsx`：问答未就绪入口。
- `main/frontend/src/app/knowledge-bases/[id]/page.tsx`：知识库详情工作台。
- `main/frontend/src/app/papers/[id]/page.tsx`：论文详情预留页。
- `main/frontend/src/app/admin/page.tsx`：后台预留页。
- `main/frontend/playwright.config.ts`：Playwright 本地 Next dev server 配置。
- `main/frontend/src/tests/auth.test.ts`：token 管理单元测试。
- `main/frontend/src/tests/upload-validation.test.ts`：上传校验单元测试。
- `main/frontend/src/tests/e2e/auth.spec.ts`：`AUTH-E2E-001`。
- `main/frontend/src/tests/e2e/knowledge-bases.spec.ts`：`FE-E2E-001`、`FE-E2E-002`。
- `main/frontend/src/tests/e2e/knowledge-base-workbench.spec.ts`：`FE-E2E-003`、`PAPER-E2E-001`。

---

### Task 1: 前端基础类型、API client、认证存储和全局样式

**Files:**
- Modify: `main/frontend/package.json`
- Modify: `main/frontend/tsconfig.json`
- Modify: `main/frontend/src/types/index.ts`
- Modify: `main/frontend/src/app/layout.tsx`
- Modify: `main/frontend/src/app/page.tsx`
- Modify: `main/frontend/src/app/dashboard/page.tsx`
- Create: `main/frontend/next-env.d.ts`
- Create: `main/frontend/scripts/readlink-eisdir-shim.cjs`
- Create: `main/frontend/src/app/globals.css`
- Create: `main/frontend/src/lib/auth.ts`
- Create: `main/frontend/src/lib/api.ts`
- Create: `main/frontend/src/lib/upload-validation.ts`
- Create: `main/frontend/src/components/app/AppShell.tsx`
- Test: `main/frontend/src/tests/auth.test.ts`
- Test: `main/frontend/src/tests/api.test.ts`
- Test: `main/frontend/src/tests/upload-validation.test.ts`

**Interfaces:**
- Produces: `getAccessToken(storage?: StorageLike): string | null`
- Produces: `setAccessToken(token: string, storage?: StorageLike): void`
- Produces: `clearAccessToken(storage?: StorageLike): void`
- Produces: `hasAccessToken(storage?: StorageLike): boolean`
- Produces: `apiClient.login(request: LoginRequest): Promise<LoginResponse>`
- Produces: `apiClient.listKnowledgeBases(): Promise<KnowledgeBaseListResponse>`
- Produces: `apiClient.createKnowledgeBase(request: CreateKnowledgeBaseRequest): Promise<KnowledgeBaseCreateResponse>`
- Produces: `apiClient.listPapers(kbId: Id): Promise<PaperListResponse>`
- Produces: `apiClient.uploadPaper(kbId: Id, file: File, copyrightConfirmed: boolean): Promise<PaperUploadResponse>`
- Produces: `validatePdfFile(file: Pick<File, "name" | "type">): string | null`

- [ ] **Step 1: Write the failing auth storage test**

Create `main/frontend/src/tests/auth.test.ts`:

```ts
import { describe, expect, it } from "vitest";
import { clearAccessToken, getAccessToken, hasAccessToken, setAccessToken, type StorageLike } from "@/lib/auth";

function createMemoryStorage(): StorageLike {
  const values = new Map<string, string>();

  return {
    getItem(key: string) {
      return values.get(key) ?? null;
    },
    setItem(key: string, value: string) {
      values.set(key, value);
    },
    removeItem(key: string) {
      values.delete(key);
    },
  };
}

describe("auth token storage", () => {
  it("stores, reads, reports, and clears the access token", () => {
    const storage = createMemoryStorage();

    expect(getAccessToken(storage)).toBeNull();
    expect(hasAccessToken(storage)).toBe(false);

    setAccessToken("token-123", storage);

    expect(getAccessToken(storage)).toBe("token-123");
    expect(hasAccessToken(storage)).toBe(true);

    clearAccessToken(storage);

    expect(getAccessToken(storage)).toBeNull();
    expect(hasAccessToken(storage)).toBe(false);
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run:

```bash
cd main/frontend
npm test -- --run src/tests/auth.test.ts
```

Expected: FAIL with an import error for `@/lib/auth`.

- [ ] **Step 3: Implement shared types**

Update `main/frontend/package.json` so `build` uses the local readlink shim:

```json
{
  "name": "paperx-frontend",
  "version": "0.1.0",
  "private": true,
  "scripts": {
    "dev": "next dev",
    "build": "node -r ./scripts/readlink-eisdir-shim.cjs ./node_modules/next/dist/bin/next build",
    "start": "next start",
    "test": "vitest",
    "test:e2e": "playwright test"
  },
  "dependencies": {
    "next": "^15.0.0",
    "react": "^19.0.0",
    "react-dom": "^19.0.0"
  },
  "devDependencies": {
    "@playwright/test": "^1.49.0",
    "@testing-library/react": "^16.0.0",
    "@types/node": "^22.0.0",
    "@types/react": "^19.0.0",
    "@types/react-dom": "^19.0.0",
    "typescript": "^5.7.0",
    "vitest": "^2.1.0"
  }
}
```

Create `main/frontend/scripts/readlink-eisdir-shim.cjs`:

```js
const fs = require("fs");

function normalizeReadlinkError(error) {
  if (error && error.code === "EISDIR") {
    error.code = "EINVAL";
  }
  return error;
}

const originalReadlink = fs.readlink;
fs.readlink = function readlink(path, options, callback) {
  if (typeof options === "function") {
    return originalReadlink.call(this, path, (error, result) => {
      options(normalizeReadlinkError(error), result);
    });
  }

  return originalReadlink.call(this, path, options, (error, result) => {
    callback(normalizeReadlinkError(error), result);
  });
};

const originalReadlinkSync = fs.readlinkSync;
fs.readlinkSync = function readlinkSync(path, options) {
  try {
    return originalReadlinkSync.call(this, path, options);
  } catch (error) {
    throw normalizeReadlinkError(error);
  }
};

if (fs.promises?.readlink) {
  const originalPromisesReadlink = fs.promises.readlink;
  fs.promises.readlink = async function readlink(path, options) {
    try {
      return await originalPromisesReadlink.call(this, path, options);
    } catch (error) {
      throw normalizeReadlinkError(error);
    }
  };
}
```

Create `main/frontend/next-env.d.ts`:

```ts
/// <reference types="next" />
/// <reference types="next/image-types/global" />
/// <reference path="./.next/types/routes.d.ts" />

// NOTE: This file should not be edited
// see https://nextjs.org/docs/app/api-reference/config/typescript for more information.
```

Replace `main/frontend/tsconfig.json` with:

```json
{
  "compilerOptions": {
    "target": "ES2022",
    "lib": ["dom", "dom.iterable", "es2022"],
    "allowJs": false,
    "skipLibCheck": true,
    "strict": true,
    "noEmit": true,
    "esModuleInterop": true,
    "module": "esnext",
    "moduleResolution": "bundler",
    "resolveJsonModule": true,
    "isolatedModules": true,
    "jsx": "preserve",
    "incremental": true,
    "paths": {
      "@/*": ["./src/*"]
    },
    "plugins": [
      {
        "name": "next"
      }
    ]
  },
  "include": ["next-env.d.ts", "**/*.ts", "**/*.tsx", ".next/types/**/*.ts"],
  "exclude": ["node_modules"]
}
```

Replace `main/frontend/src/types/index.ts` with:

```ts
export type Id = string | number;

export type UserProfile = {
  id: Id;
  username: string;
  roles: string[];
  paidEnabled: boolean;
};

export type LoginRequest = {
  username: string;
  password: string;
};

export type LoginResponse = {
  accessToken: string;
  refreshToken: string;
  userProfile: UserProfile;
};

export type ApiErrorBody = {
  code: string;
  message?: string;
};

export type KnowledgeBase = {
  id: Id;
  ownerId: Id;
  name: string;
  researchArea: string;
  description: string;
  tags: string[];
  visibility: string;
  domain: string;
};

export type CreateKnowledgeBaseRequest = {
  name: string;
  researchArea: string;
  description: string;
  tags: string[];
  visibility: string;
  domain: string;
};

export type KnowledgeBaseCreateResponse = {
  knowledgeBase: KnowledgeBase;
};

export type KnowledgeBaseListResponse = {
  list: KnowledgeBase[];
  total: number;
};

export type PaperStatus = "PROCESSING" | "PARSED" | "FAILED";

export type Paper = {
  id: Id;
  originalFilename: string;
  status: PaperStatus;
  fileSize?: number;
  createdAt?: string;
  errorCode?: string;
  errorMessage?: string;
};

export type PaperListResponse = {
  list: Paper[];
  total: number;
};

export type PaperUploadResponse = {
  paperId: Id;
  parseTaskId: Id;
  status: PaperStatus;
};
```

- [ ] **Step 4: Implement auth storage helpers**

Create `main/frontend/src/lib/auth.ts`:

```ts
const ACCESS_TOKEN_KEY = "paperx.accessToken";

export type StorageLike = Pick<Storage, "getItem" | "setItem" | "removeItem">;

function resolveStorage(storage?: StorageLike): StorageLike | null {
  if (storage) {
    return storage;
  }

  if (typeof window === "undefined") {
    return null;
  }

  return window.localStorage;
}

export function getAccessToken(storage?: StorageLike): string | null {
  return resolveStorage(storage)?.getItem(ACCESS_TOKEN_KEY) ?? null;
}

export function setAccessToken(token: string, storage?: StorageLike): void {
  resolveStorage(storage)?.setItem(ACCESS_TOKEN_KEY, token);
}

export function clearAccessToken(storage?: StorageLike): void {
  resolveStorage(storage)?.removeItem(ACCESS_TOKEN_KEY);
}

export function hasAccessToken(storage?: StorageLike): boolean {
  return Boolean(getAccessToken(storage));
}
```

- [ ] **Step 5: Implement API client**

Create `main/frontend/src/lib/api.ts`:

```ts
import { getAccessToken } from "@/lib/auth";
import type {
  CreateKnowledgeBaseRequest,
  KnowledgeBaseCreateResponse,
  KnowledgeBaseListResponse,
  LoginRequest,
  LoginResponse,
  PaperListResponse,
  PaperUploadResponse,
  Id,
} from "@/types";

const API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api/v1";

export class ApiClientError extends Error {
  readonly status: number;
  readonly code: string;

  constructor(status: number, code: string, message: string) {
    super(message);
    this.name = "ApiClientError";
    this.status = status;
    this.code = code;
  }
}

async function parseError(response: Response): Promise<ApiClientError> {
  try {
    const body = (await response.json()) as { code?: string; message?: string };
    const code = body.code ?? `HTTP_${response.status}`;
    return new ApiClientError(response.status, code, body.message ?? code);
  } catch {
    const code = `HTTP_${response.status}`;
    return new ApiClientError(response.status, code, code);
  }
}

async function requestJson<T>(path: string, init: RequestInit = {}): Promise<T> {
  const token = getAccessToken();
  const headers = new Headers(init.headers);

  if (!(init.body instanceof FormData)) {
    headers.set("Content-Type", "application/json");
  }

  if (token) {
    headers.set("Authorization", `Bearer ${token}`);
  }

  const response = await fetch(`${API_BASE_URL}${path}`, {
    ...init,
    headers,
  });

  if (!response.ok) {
    throw await parseError(response);
  }

  return (await response.json()) as T;
}

export const apiClient = {
  login(request: LoginRequest): Promise<LoginResponse> {
    return requestJson<LoginResponse>("/auth/login", {
      method: "POST",
      body: JSON.stringify(request),
    });
  },

  listKnowledgeBases(): Promise<KnowledgeBaseListResponse> {
    return requestJson<KnowledgeBaseListResponse>("/knowledge-bases");
  },

  createKnowledgeBase(request: CreateKnowledgeBaseRequest): Promise<KnowledgeBaseCreateResponse> {
    return requestJson<KnowledgeBaseCreateResponse>("/knowledge-bases", {
      method: "POST",
      body: JSON.stringify(request),
    });
  },

  listPapers(kbId: Id): Promise<PaperListResponse> {
    return requestJson<PaperListResponse>(`/knowledge-bases/${kbId}/papers`);
  },

  uploadPaper(kbId: Id, file: File, copyrightConfirmed: boolean): Promise<PaperUploadResponse> {
    const form = new FormData();
    form.set("file", file);
    form.set("copyrightConfirmed", String(copyrightConfirmed));

    return requestJson<PaperUploadResponse>(`/knowledge-bases/${kbId}/papers`, {
      method: "POST",
      body: form,
    });
  },
};
```

- [ ] **Step 6: Add app shell and global styles**

Create `main/frontend/src/components/app/AppShell.tsx`:

```tsx
import type { ReactNode } from "react";
import Link from "next/link";

type AppShellProps = {
  title: string;
  eyebrow?: string;
  children: ReactNode;
};

export function AppShell({ title, eyebrow, children }: AppShellProps) {
  return (
    <div className="app-shell">
      <aside className="side-nav" aria-label="主导航">
        <Link className="brand" href="/knowledge-bases">
          PaperX
        </Link>
        <nav className="nav-links">
          <Link href="/knowledge-bases">研究库</Link>
          <Link href="/papers">论文</Link>
          <Link href="/admin">后台</Link>
        </nav>
      </aside>
      <div className="app-main">
        <header className="context-bar">
          {eyebrow ? <span>{eyebrow}</span> : null}
          <h1>{title}</h1>
        </header>
        <main className="workspace">{children}</main>
      </div>
    </div>
  );
}
```

Create `main/frontend/src/app/globals.css`:

```css
:root {
  --paper: #f7f6f2;
  --ink: #1f2933;
  --muted: #5f6b76;
  --annotation: #1f6f5b;
  --processing: #b7791f;
  --success: #2f855a;
  --failure: #c53030;
  --line: #d8d4c8;
  --surface: #fffdf8;
}

* {
  box-sizing: border-box;
}

body {
  margin: 0;
  background: var(--paper);
  color: var(--ink);
  font-family: Arial, "Microsoft YaHei", sans-serif;
}

a {
  color: inherit;
  text-decoration: none;
}

button,
input,
textarea,
select {
  font: inherit;
}

.app-shell {
  display: grid;
  grid-template-columns: 232px 1fr;
  min-height: 100vh;
}

.side-nav {
  border-right: 1px solid var(--line);
  background: #efede6;
  padding: 24px 18px;
}

.brand {
  display: block;
  font-weight: 700;
  margin-bottom: 28px;
}

.nav-links {
  display: grid;
  gap: 8px;
}

.nav-links a {
  border-radius: 6px;
  color: var(--muted);
  padding: 9px 10px;
}

.nav-links a:hover,
.nav-links a:focus-visible {
  background: #e4e0d4;
  color: var(--ink);
  outline: none;
}

.app-main {
  min-width: 0;
}

.context-bar {
  border-bottom: 1px solid var(--line);
  padding: 22px 32px 18px;
}

.context-bar span,
.eyebrow {
  color: var(--annotation);
  font-size: 13px;
  font-weight: 700;
}

.context-bar h1,
.login-copy h1 {
  font-size: 30px;
  line-height: 1.2;
  margin: 6px 0 0;
}

.workspace {
  padding: 28px 32px;
}

.toolbar {
  align-items: center;
  display: flex;
  gap: 16px;
  justify-content: space-between;
  margin-bottom: 20px;
}

.grid-two {
  display: grid;
  gap: 18px;
  grid-template-columns: minmax(0, 1fr) 320px;
}

.panel,
.kb-card {
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 8px;
  padding: 18px;
}

.kb-list {
  display: grid;
  gap: 12px;
}

.kb-card h2,
.panel h2 {
  font-size: 18px;
  margin: 0 0 8px;
}

.meta,
.empty-state,
.panel p {
  color: var(--muted);
}

.tag-row {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 10px;
}

.tag {
  border: 1px solid var(--line);
  border-radius: 999px;
  color: var(--muted);
  font-size: 12px;
  padding: 3px 8px;
}

.form-grid {
  display: grid;
  gap: 12px;
}

.form-grid label,
.login-form label,
.upload-panel label {
  display: grid;
  gap: 6px;
  font-weight: 700;
}

.input {
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 6px;
  color: var(--ink);
  min-height: 40px;
  padding: 8px 10px;
}

textarea.input {
  min-height: 88px;
  resize: vertical;
}

.button {
  background: var(--annotation);
  border: 1px solid var(--annotation);
  border-radius: 6px;
  color: white;
  cursor: pointer;
  font-weight: 700;
  min-height: 40px;
  padding: 8px 14px;
}

.button:disabled {
  cursor: not-allowed;
  opacity: 0.56;
}

.button-secondary {
  background: transparent;
  color: var(--annotation);
}

.table {
  background: var(--surface);
  border: 1px solid var(--line);
  border-collapse: collapse;
  width: 100%;
}

.table th,
.table td {
  border-bottom: 1px solid var(--line);
  padding: 12px;
  text-align: left;
}

.status-badge {
  border-radius: 999px;
  display: inline-flex;
  font-size: 12px;
  font-weight: 700;
  padding: 4px 8px;
}

.status-processing {
  background: #fff3d6;
  color: var(--processing);
}

.status-parsed {
  background: #def7ec;
  color: var(--success);
}

.status-failed {
  background: #fde2e2;
  color: var(--failure);
}

.error-text {
  color: var(--failure);
  font-weight: 700;
}

.login-page {
  align-items: center;
  display: grid;
  gap: 36px;
  grid-template-columns: minmax(0, 1fr) 380px;
  min-height: 100vh;
  padding: 48px;
}

.login-form {
  display: grid;
  gap: 14px;
}

@media (max-width: 820px) {
  .app-shell,
  .grid-two,
  .login-page {
    grid-template-columns: 1fr;
  }

  .side-nav {
    border-bottom: 1px solid var(--line);
    border-right: 0;
  }
}
```

- [ ] **Step 7: Wire layout and redirects**

Replace `main/frontend/src/app/layout.tsx`:

```tsx
import type { Metadata } from "next";
import type { ReactNode } from "react";
import "./globals.css";

export const metadata: Metadata = {
  title: "PaperX 研究助手",
  description: "面向科研论文管理、解析和证据问答的研究工作台",
};

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="zh-CN">
      <body>{children}</body>
    </html>
  );
}
```

Replace `main/frontend/src/app/page.tsx`:

```tsx
import { redirect } from "next/navigation";

export default function HomePage() {
  redirect("/knowledge-bases");
}
```

Replace `main/frontend/src/app/dashboard/page.tsx`:

```tsx
import { redirect } from "next/navigation";

export default function DashboardPage() {
  redirect("/knowledge-bases");
}
```

- [ ] **Step 8: Run test and build**

Run:

```bash
cd main/frontend
npm test -- --run src/tests/auth.test.ts
npm run build
```

Expected: the auth test passes and Next build succeeds.

- [ ] **Step 9: Commit**

```bash
git add main/frontend/package.json main/frontend/tsconfig.json main/frontend/next-env.d.ts main/frontend/scripts/readlink-eisdir-shim.cjs main/frontend/src/types/index.ts main/frontend/src/lib/auth.ts main/frontend/src/lib/api.ts main/frontend/src/app main/frontend/src/components/app main/frontend/src/tests/auth.test.ts
git commit -m "feat: add frontend app foundation"
```

---

### Task 2: 登录页和 `AUTH-E2E-001`

**Files:**
- Create: `main/frontend/playwright.config.ts`
- Create: `main/frontend/src/components/auth/LoginForm.tsx`
- Modify: `main/frontend/src/app/login/page.tsx`
- Test: `main/frontend/src/tests/e2e/auth.spec.ts`

**Interfaces:**
- Consumes: `apiClient.login(request: LoginRequest): Promise<LoginResponse>`
- Consumes: `setAccessToken(token: string): void`
- Produces: `LoginForm` client component

- [ ] **Step 1: Write failing Playwright test**

Create `main/frontend/playwright.config.ts`:

```ts
import { defineConfig, devices } from "@playwright/test";

export default defineConfig({
  testDir: "./src/tests/e2e",
  use: {
    baseURL: "http://127.0.0.1:3100",
    trace: "on-first-retry",
  },
  webServer: {
    command: "npm run dev -- --hostname 127.0.0.1 --port 3100",
    url: "http://127.0.0.1:3100",
    reuseExistingServer: true,
    timeout: 120_000,
  },
  projects: [
    {
      name: "chromium",
      use: { ...devices["Desktop Chrome"] },
    },
  ],
});
```

Create `main/frontend/src/tests/e2e/auth.spec.ts`:

```ts
import { expect, test } from "@playwright/test";

test("AUTH-E2E-001 登录后进入我的研究库", async ({ page }) => {
  await page.route("**/api/v1/auth/login", async (route) => {
    await route.fulfill({
      status: 200,
      contentType: "application/json",
      body: JSON.stringify({
        accessToken: "token-123",
        refreshToken: "refresh-123",
        userProfile: {
          id: 1001,
          username: "demo",
          roles: ["USER"],
          paidEnabled: true,
        },
      }),
    });
  });

  await page.route("**/api/v1/knowledge-bases", async (route) => {
    await route.fulfill({
      status: 200,
      contentType: "application/json",
      body: JSON.stringify({ list: [], total: 0 }),
    });
  });

  await page.goto("/login");
  await page.getByLabel("用户名").fill("demo");
  await page.getByLabel("密码").fill("password123");
  await page.getByRole("button", { name: "登录" }).click();

  await expect(page).toHaveURL(/\/knowledge-bases$/);
  await expect(page.getByRole("heading", { name: "我的研究库" })).toBeVisible();
});
```

- [ ] **Step 2: Run test to verify it fails**

Run:

```bash
cd main/frontend
npm run test:e2e -- auth.spec.ts
```

Expected: FAIL because the login page does not expose username/password controls or redirect.

- [ ] **Step 3: Implement LoginForm**

Create `main/frontend/src/components/auth/LoginForm.tsx`:

```tsx
"use client";

import { FormEvent, useState } from "react";
import { useRouter } from "next/navigation";
import { apiClient, ApiClientError } from "@/lib/api";
import { setAccessToken } from "@/lib/auth";

export function LoginForm() {
  const router = useRouter();
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setErrorCode(null);
    setSubmitting(true);

    try {
      const response = await apiClient.login({ username, password });
      setAccessToken(response.accessToken);
      router.push("/knowledge-bases");
    } catch (error) {
      setErrorCode(error instanceof ApiClientError ? error.code : "LOGIN_FAILED");
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <form className="login-form" onSubmit={handleSubmit}>
      <label>
        用户名
        <input className="input" value={username} onChange={(event) => setUsername(event.target.value)} />
      </label>
      <label>
        密码
        <input className="input" type="password" value={password} onChange={(event) => setPassword(event.target.value)} />
      </label>
      {errorCode ? <p className="error-text">登录失败：{errorCode}</p> : null}
      <button className="button" type="submit" disabled={submitting}>
        {submitting ? "登录中" : "登录"}
      </button>
    </form>
  );
}
```

- [ ] **Step 4: Implement login page**

Replace `main/frontend/src/app/login/page.tsx`:

```tsx
import { LoginForm } from "@/components/auth/LoginForm";

export default function LoginPage() {
  return (
    <main className="login-page">
      <section className="login-copy">
        <p className="eyebrow">PaperX 研究助手</p>
        <h1>进入你的研究工作台</h1>
        <p>管理论文、跟踪解析状态，并为后续证据问答准备知识库。</p>
      </section>
      <section className="panel login-panel" aria-label="登录表单">
        <LoginForm />
      </section>
    </main>
  );
}
```

- [ ] **Step 5: Run E2E and build**

Run:

```bash
cd main/frontend
npm run test:e2e -- auth.spec.ts
npm run build
```

Expected: `AUTH-E2E-001` passes and build succeeds.

- [ ] **Step 6: Commit**

```bash
git add main/frontend/playwright.config.ts main/frontend/src/components/auth main/frontend/src/app/login/page.tsx main/frontend/src/tests/e2e/auth.spec.ts
git commit -m "feat: add frontend login flow"
```

---

### Task 3: 我的研究库、知识库列表和创建流程

**Files:**
- Create: `main/frontend/src/components/knowledge-base/KnowledgeBaseList.tsx`
- Create: `main/frontend/src/components/knowledge-base/KnowledgeBaseCreateDialog.tsx`
- Create: `main/frontend/src/components/knowledge-base/KnowledgeBaseSummary.tsx`
- Modify: `main/frontend/src/app/knowledge-bases/page.tsx`
- Test: `main/frontend/src/tests/e2e/knowledge-bases.spec.ts`

**Interfaces:**
- Consumes: `apiClient.listKnowledgeBases(): Promise<KnowledgeBaseListResponse>`
- Consumes: `apiClient.createKnowledgeBase(request: CreateKnowledgeBaseRequest): Promise<KnowledgeBaseCreateResponse>`
- Produces: `/knowledge-bases` authenticated client page

- [ ] **Step 1: Write failing E2E tests**

Create `main/frontend/src/tests/e2e/knowledge-bases.spec.ts`:

```ts
import { expect, test } from "@playwright/test";

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => {
    window.localStorage.setItem("paperx.accessToken", "token-123");
  });
});

test("FE-E2E-001 只展示当前用户自己的知识库", async ({ page }) => {
  await page.route("**/api/v1/knowledge-bases", async (route) => {
    await route.fulfill({
      status: 200,
      contentType: "application/json",
      body: JSON.stringify({
        list: [
          {
            id: 3001,
            ownerId: 1001,
            name: "LLM 论文",
            researchArea: "NLP",
            description: "大模型阅读笔记",
            tags: ["llm", "rag"],
            visibility: "PRIVATE",
            domain: "computer-science",
          },
          {
            id: 3002,
            ownerId: 1001,
            name: "视觉论文",
            researchArea: "CV",
            description: "多模态论文",
            tags: ["vision"],
            visibility: "PRIVATE",
            domain: "computer-science",
          },
        ],
        total: 2,
      }),
    });
  });

  await page.goto("/knowledge-bases");

  await expect(page.getByRole("heading", { name: "我的研究库" })).toBeVisible();
  await expect(page.getByText("LLM 论文")).toBeVisible();
  await expect(page.getByText("视觉论文")).toBeVisible();
  await expect(page.getByText("共 2 个知识库")).toBeVisible();
});

test("FE-E2E-002 创建知识库后出现在首页", async ({ page }) => {
  let created = false;

  await page.route("**/api/v1/knowledge-bases", async (route) => {
    if (route.request().method() === "POST") {
      created = true;
      await route.fulfill({
        status: 200,
        contentType: "application/json",
        body: JSON.stringify({
          knowledgeBase: {
            id: 3003,
            ownerId: 1001,
            name: "RAG 评测",
            researchArea: "NLP",
            description: "RAG 评测论文",
            tags: ["rag", "eval"],
            visibility: "PRIVATE",
            domain: "computer-science",
          },
        }),
      });
      return;
    }

    await route.fulfill({
      status: 200,
      contentType: "application/json",
      body: JSON.stringify({
        list: created
          ? [
              {
                id: 3003,
                ownerId: 1001,
                name: "RAG 评测",
                researchArea: "NLP",
                description: "RAG 评测论文",
                tags: ["rag", "eval"],
                visibility: "PRIVATE",
                domain: "computer-science",
              },
            ]
          : [],
        total: created ? 1 : 0,
      }),
    });
  });

  await page.goto("/knowledge-bases");
  await page.getByRole("button", { name: "创建知识库" }).click();
  await page.getByLabel("名称").fill("RAG 评测");
  await page.getByLabel("研究方向").fill("NLP");
  await page.getByLabel("描述").fill("RAG 评测论文");
  await page.getByLabel("标签").fill("rag, eval");
  await page.getByRole("button", { name: "保存知识库" }).click();

  await expect(page.getByText("RAG 评测")).toBeVisible();
  await expect(page.getByText("共 1 个知识库")).toBeVisible();
});
```

- [ ] **Step 2: Run test to verify it fails**

Run:

```bash
cd main/frontend
npm run test:e2e -- knowledge-bases.spec.ts
```

Expected: FAIL because `/knowledge-bases` is still a minimal page.

- [ ] **Step 3: Implement knowledge base components**

Create `main/frontend/src/components/knowledge-base/KnowledgeBaseList.tsx`:

```tsx
import Link from "next/link";
import type { KnowledgeBase } from "@/types";

export function KnowledgeBaseList({ items }: { items: KnowledgeBase[] }) {
  if (items.length === 0) {
    return <p className="empty-state">还没有知识库。创建第一个研究库后，可以上传 PDF 并跟踪解析状态。</p>;
  }

  return (
    <div className="kb-list">
      {items.map((item) => (
        <Link className="kb-card" href={`/knowledge-bases/${item.id}`} key={item.id}>
          <h2>{item.name}</h2>
          <p>{item.description}</p>
          <p className="meta">
            {item.researchArea} · {item.domain} · {item.visibility}
          </p>
          <div className="tag-row">
            {item.tags.map((tag) => (
              <span className="tag" key={tag}>
                {tag}
              </span>
            ))}
          </div>
        </Link>
      ))}
    </div>
  );
}
```

Create `main/frontend/src/components/knowledge-base/KnowledgeBaseSummary.tsx`:

```tsx
export function KnowledgeBaseSummary({ total }: { total: number }) {
  return <p className="meta">共 {total} 个知识库</p>;
}
```

Create `main/frontend/src/components/knowledge-base/KnowledgeBaseCreateDialog.tsx`:

```tsx
"use client";

import { FormEvent, useState } from "react";
import type { CreateKnowledgeBaseRequest } from "@/types";

type KnowledgeBaseCreateDialogProps = {
  onCreate: (request: CreateKnowledgeBaseRequest) => Promise<void>;
};

export function KnowledgeBaseCreateDialog({ onCreate }: KnowledgeBaseCreateDialogProps) {
  const [open, setOpen] = useState(false);
  const [name, setName] = useState("");
  const [researchArea, setResearchArea] = useState("");
  const [description, setDescription] = useState("");
  const [tags, setTags] = useState("");
  const [domain, setDomain] = useState("computer-science");
  const [visibility, setVisibility] = useState("PRIVATE");
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitting(true);

    await onCreate({
      name,
      researchArea,
      description,
      tags: tags.split(",").map((tag) => tag.trim()).filter(Boolean),
      visibility,
      domain,
    });

    setName("");
    setResearchArea("");
    setDescription("");
    setTags("");
    setDomain("computer-science");
    setVisibility("PRIVATE");
    setSubmitting(false);
    setOpen(false);
  }

  return (
    <div>
      <button className="button" type="button" onClick={() => setOpen((value) => !value)}>
        创建知识库
      </button>
      {open ? (
        <form className="panel form-grid" onSubmit={handleSubmit}>
          <label>
            名称
            <input className="input" value={name} onChange={(event) => setName(event.target.value)} required />
          </label>
          <label>
            研究方向
            <input className="input" value={researchArea} onChange={(event) => setResearchArea(event.target.value)} required />
          </label>
          <label>
            描述
            <textarea className="input" value={description} onChange={(event) => setDescription(event.target.value)} required />
          </label>
          <label>
            标签
            <input className="input" value={tags} onChange={(event) => setTags(event.target.value)} />
          </label>
          <label>
            可见性
            <select className="input" value={visibility} onChange={(event) => setVisibility(event.target.value)}>
              <option value="PRIVATE">PRIVATE</option>
            </select>
          </label>
          <label>
            领域
            <input className="input" value={domain} onChange={(event) => setDomain(event.target.value)} required />
          </label>
          <button className="button" type="submit" disabled={submitting}>
            保存知识库
          </button>
        </form>
      ) : null}
    </div>
  );
}
```

- [ ] **Step 4: Implement `/knowledge-bases` page**

Replace `main/frontend/src/app/knowledge-bases/page.tsx` with a client page that:

```tsx
"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { KnowledgeBaseCreateDialog } from "@/components/knowledge-base/KnowledgeBaseCreateDialog";
import { KnowledgeBaseList } from "@/components/knowledge-base/KnowledgeBaseList";
import { KnowledgeBaseSummary } from "@/components/knowledge-base/KnowledgeBaseSummary";
import { apiClient, ApiClientError } from "@/lib/api";
import { hasAccessToken } from "@/lib/auth";
import type { CreateKnowledgeBaseRequest, KnowledgeBase } from "@/types";

export default function KnowledgeBasesPage() {
  const router = useRouter();
  const [items, setItems] = useState<KnowledgeBase[]>([]);
  const [loading, setLoading] = useState(true);
  const [errorCode, setErrorCode] = useState<string | null>(null);

  async function loadKnowledgeBases() {
    setErrorCode(null);
    const response = await apiClient.listKnowledgeBases();
    setItems(response.list);
  }

  useEffect(() => {
    if (!hasAccessToken()) {
      router.replace("/login");
      return;
    }

    loadKnowledgeBases()
      .catch((error) => setErrorCode(error instanceof ApiClientError ? error.code : "KB_LOAD_FAILED"))
      .finally(() => setLoading(false));
  }, [router]);

  async function handleCreate(request: CreateKnowledgeBaseRequest) {
    await apiClient.createKnowledgeBase(request);
    await loadKnowledgeBases();
  }

  return (
    <AppShell title="我的研究库" eyebrow="Knowledge bases">
      <section className="toolbar">
        <KnowledgeBaseSummary total={items.length} />
        <KnowledgeBaseCreateDialog onCreate={handleCreate} />
      </section>
      {loading ? <p>正在加载研究库</p> : null}
      {errorCode ? <p className="error-text">加载失败：{errorCode}</p> : null}
      {!loading && !errorCode ? <KnowledgeBaseList items={items} /> : null}
    </AppShell>
  );
}
```

- [ ] **Step 5: Run E2E and build**

Run:

```bash
cd main/frontend
npm run test:e2e -- knowledge-bases.spec.ts
npm run build
```

Expected: `FE-E2E-001` and `FE-E2E-002` pass; build succeeds.

- [ ] **Step 6: Commit**

```bash
git add main/frontend/src/components/knowledge-base main/frontend/src/app/knowledge-bases/page.tsx main/frontend/src/tests/e2e/knowledge-bases.spec.ts
git commit -m "feat: add knowledge base workspace list"
```

---

### Task 4: 知识库详情工作台、上传校验、论文列表和解析状态

> `validatePdfFile` 及其单元测试已移至 Task 1；本任务仅消费该共享 helper。以下遗留的上传校验创建/测试步骤由 Task 1 取代，不应重复执行。

**Files:**
- Create: `main/frontend/src/components/paper/PaperStatusBadge.tsx`
- Create: `main/frontend/src/components/paper/PaperList.tsx`
- Create: `main/frontend/src/components/paper/PaperUploadPanel.tsx`
- Create: `main/frontend/src/components/qa/AskEntryPanel.tsx`
- Create: `main/frontend/src/app/knowledge-bases/[id]/page.tsx`
- Test: `main/frontend/src/tests/e2e/knowledge-base-workbench.spec.ts`

**Interfaces:**
- Consumes: `apiClient.listPapers(kbId: Id): Promise<PaperListResponse>`
- Consumes: `apiClient.uploadPaper(kbId: Id, file: File, copyrightConfirmed: boolean): Promise<PaperUploadResponse>`
- Consumes: `validatePdfFile(file: Pick<File, "name" | "type">): string | null` from Task 1
- Produces: `PaperUploadPanel`
- Produces: `PaperList`
- Produces: `/knowledge-bases/[id]`

- [ ] **Step 1: Write failing upload validation unit test**

Create `main/frontend/src/tests/upload-validation.test.ts`:

```ts
import { describe, expect, it } from "vitest";
import { validatePdfFile } from "@/lib/upload-validation";

describe("FE-UNIT-002 upload validation", () => {
  it("accepts PDF files by content type", () => {
    expect(validatePdfFile({ name: "paper.pdf", type: "application/pdf" })).toBeNull();
  });

  it("accepts PDF files by extension when the browser omits the type", () => {
    expect(validatePdfFile({ name: "paper.PDF", type: "" })).toBeNull();
  });

  it("rejects non-PDF files with a stable message", () => {
    expect(validatePdfFile({ name: "notes.docx", type: "application/vnd.openxmlformats-officedocument.wordprocessingml.document" })).toBe("只能上传 PDF 文件");
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run:

```bash
cd main/frontend
npm test -- --run src/tests/upload-validation.test.ts
```

Expected: FAIL because `@/lib/upload-validation` does not exist.

- [ ] **Step 3: Implement upload validation**

Create `main/frontend/src/lib/upload-validation.ts`:

```ts
type FileLike = Pick<File, "name" | "type">;

export function validatePdfFile(file: FileLike): string | null {
  const hasPdfType = file.type === "application/pdf";
  const hasPdfName = file.name.toLowerCase().endsWith(".pdf");

  if (hasPdfType || hasPdfName) {
    return null;
  }

  return "只能上传 PDF 文件";
}
```

- [ ] **Step 4: Write failing workbench E2E test**

Create `main/frontend/src/tests/e2e/knowledge-base-workbench.spec.ts`:

```ts
import { expect, test } from "@playwright/test";

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => {
    window.localStorage.setItem("paperx.accessToken", "token-123");
  });
});

test("FE-E2E-003 知识库详情展示论文列表、上传、统计和问答入口", async ({ page }) => {
  await page.route("**/api/v1/knowledge-bases/3001/papers", async (route) => {
    await route.fulfill({
      status: 200,
      contentType: "application/json",
      body: JSON.stringify({
        list: [
          {
            id: 4001,
            originalFilename: "attention.pdf",
            status: "PARSED",
            fileSize: 128,
            createdAt: "2026-07-18T06:00:00Z",
          },
          {
            id: 4002,
            originalFilename: "rag.pdf",
            status: "PROCESSING",
            fileSize: 256,
            createdAt: "2026-07-18T06:10:00Z",
          },
        ],
        total: 2,
      }),
    });
  });

  await page.goto("/knowledge-bases/3001");

  await expect(page.getByRole("heading", { name: "知识库工作台" })).toBeVisible();
  await expect(page.getByText("上传 PDF")).toBeVisible();
  await expect(page.getByText("attention.pdf")).toBeVisible();
  await expect(page.getByText("已解析")).toBeVisible();
  await expect(page.getByText("解析中")).toBeVisible();
  await expect(page.getByText("询问这个知识库")).toBeVisible();
});

test("PAPER-E2E-001 上传 PDF 后展示解析中状态", async ({ page }) => {
  let uploaded = false;

  await page.route("**/api/v1/knowledge-bases/3001/papers", async (route) => {
    if (route.request().method() === "POST") {
      uploaded = true;
      await route.fulfill({
        status: 200,
        contentType: "application/json",
        body: JSON.stringify({ paperId: 4003, parseTaskId: 5003, status: "PROCESSING" }),
      });
      return;
    }

    await route.fulfill({
      status: 200,
      contentType: "application/json",
      body: JSON.stringify({
        list: uploaded
          ? [{ id: 4003, originalFilename: "new-paper.pdf", status: "PROCESSING", fileSize: 12 }]
          : [],
        total: uploaded ? 1 : 0,
      }),
    });
  });

  await page.goto("/knowledge-bases/3001");
  await page.getByLabel("选择 PDF").setInputFiles({
    name: "new-paper.pdf",
    mimeType: "application/pdf",
    buffer: Buffer.from("%PDF-1.7"),
  });
  await page.getByLabel("我确认有权上传并解析该 PDF").check();
  await page.getByRole("button", { name: "上传 PDF" }).click();

  await expect(page.getByText("new-paper.pdf")).toBeVisible();
  await expect(page.getByText("解析中")).toBeVisible();
});
```

- [ ] **Step 5: Run tests to verify workbench fails and validation passes**

Run:

```bash
cd main/frontend
npm test -- --run src/tests/upload-validation.test.ts
npm run test:e2e -- knowledge-base-workbench.spec.ts
```

Expected: unit test passes; E2E fails because workbench route and components do not exist.

- [ ] **Step 6: Implement paper and QA components**

Create:

```tsx
// PaperStatusBadge.tsx
import type { PaperStatus } from "@/types";

const labels: Record<PaperStatus, string> = {
  PROCESSING: "解析中",
  PARSED: "已解析",
  FAILED: "解析失败",
};

export function PaperStatusBadge({ status }: { status: PaperStatus }) {
  return <span className={`status-badge status-${status.toLowerCase()}`}>{labels[status]}</span>;
}
```

```tsx
// PaperList.tsx
import Link from "next/link";
import type { Paper } from "@/types";
import { PaperStatusBadge } from "@/components/paper/PaperStatusBadge";

export function PaperList({ papers }: { papers: Paper[] }) {
  if (papers.length === 0) {
    return <p className="empty-state">还没有论文。上传第一篇 PDF 后会显示解析状态。</p>;
  }

  return (
    <table className="table">
      <thead>
        <tr>
          <th>论文</th>
          <th>状态</th>
          <th>大小</th>
        </tr>
      </thead>
      <tbody>
        {papers.map((paper) => (
          <tr key={paper.id}>
            <td>
              <Link href={`/papers/${paper.id}`}>{paper.originalFilename}</Link>
              {paper.status === "FAILED" && paper.errorCode ? <p className="error-text">{paper.errorCode}</p> : null}
            </td>
            <td>
              <PaperStatusBadge status={paper.status} />
            </td>
            <td>{paper.fileSize ? `${paper.fileSize} B` : "未知"}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
```

```tsx
// AskEntryPanel.tsx
export function AskEntryPanel() {
  return (
    <section className="panel">
      <h2>询问这个知识库</h2>
      <p>问答 API 接入后，可以在这里基于当前知识库提问并查看引用证据。</p>
      <button className="button button-secondary" type="button" disabled>
        问答未接入
      </button>
    </section>
  );
}
```

Create `main/frontend/src/components/paper/PaperUploadPanel.tsx`:

```tsx
"use client";

import { FormEvent, useState } from "react";
import { validatePdfFile } from "@/lib/upload-validation";

type PaperUploadPanelProps = {
  onUpload: (file: File, copyrightConfirmed: boolean) => Promise<void>;
};

export function PaperUploadPanel({ onUpload }: PaperUploadPanelProps) {
  const [file, setFile] = useState<File | null>(null);
  const [copyrightConfirmed, setCopyrightConfirmed] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  function handleFileChange(selectedFile: File | null) {
    setFile(selectedFile);
    setError(selectedFile ? validatePdfFile(selectedFile) : null);
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);

    if (!file) {
      setError("请选择 PDF 文件");
      return;
    }

    const fileError = validatePdfFile(file);
    if (fileError) {
      setError(fileError);
      return;
    }

    if (!copyrightConfirmed) {
      setError("请先确认版权声明");
      return;
    }

    setSubmitting(true);
    try {
      await onUpload(file, copyrightConfirmed);
      setFile(null);
      setCopyrightConfirmed(false);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <form className="panel upload-panel form-grid" onSubmit={handleSubmit}>
      <h2>上传 PDF</h2>
      <label>
        选择 PDF
        <input
          className="input"
          type="file"
          accept="application/pdf,.pdf"
          onChange={(event) => handleFileChange(event.target.files?.[0] ?? null)}
        />
      </label>
      <label>
        <input
          type="checkbox"
          checked={copyrightConfirmed}
          onChange={(event) => setCopyrightConfirmed(event.target.checked)}
        />
        我确认有权上传并解析该 PDF
      </label>
      {error ? <p className="error-text">{error}</p> : null}
      <button className="button" type="submit" disabled={submitting}>
        {submitting ? "上传中" : "上传 PDF"}
      </button>
    </form>
  );
}
```

- [ ] **Step 7: Implement `/knowledge-bases/[id]` workbench**

Create `main/frontend/src/app/knowledge-bases/[id]/page.tsx`:

```tsx
"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { PaperList } from "@/components/paper/PaperList";
import { PaperUploadPanel } from "@/components/paper/PaperUploadPanel";
import { AskEntryPanel } from "@/components/qa/AskEntryPanel";
import { apiClient, ApiClientError } from "@/lib/api";
import { hasAccessToken } from "@/lib/auth";
import type { Id, Paper } from "@/types";

export default function KnowledgeBaseWorkbenchPage() {
  const params = useParams<{ id: string }>();
  const router = useRouter();
  const kbId = params.id as Id;
  const [papers, setPapers] = useState<Paper[]>([]);
  const [loading, setLoading] = useState(true);
  const [errorCode, setErrorCode] = useState<string | null>(null);

  const processingCount = useMemo(() => papers.filter((paper) => paper.status === "PROCESSING").length, [papers]);

  const loadPapers = useCallback(async () => {
    const response = await apiClient.listPapers(kbId);
    setPapers(response.list);
  }, [kbId]);

  useEffect(() => {
    if (!hasAccessToken()) {
      router.replace("/login");
      return;
    }

    loadPapers()
      .catch((error) => setErrorCode(error instanceof ApiClientError ? error.code : "PAPER_LOAD_FAILED"))
      .finally(() => setLoading(false));
  }, [loadPapers, router]);

  useEffect(() => {
    if (processingCount === 0) {
      return;
    }

    const timer = window.setInterval(() => {
      loadPapers().catch((error) => setErrorCode(error instanceof ApiClientError ? error.code : "PAPER_LOAD_FAILED"));
    }, 5000);

    return () => window.clearInterval(timer);
  }, [loadPapers, processingCount]);

  async function handleUpload(file: File, copyrightConfirmed: boolean) {
    setErrorCode(null);
    try {
      await apiClient.uploadPaper(kbId, file, copyrightConfirmed);
      await loadPapers();
    } catch (error) {
      setErrorCode(error instanceof ApiClientError ? error.code : "PAPER_UPLOAD_FAILED");
    }
  }

  return (
    <AppShell title="知识库工作台" eyebrow={`Knowledge base ${kbId}`}>
      <section className="toolbar">
        <p className="meta">
          共 {papers.length} 篇论文 · {processingCount} 篇解析中
        </p>
      </section>
      {errorCode ? <p className="error-text">操作失败：{errorCode}</p> : null}
      <div className="grid-two">
        <section>
          <PaperUploadPanel onUpload={handleUpload} />
          {loading ? <p>正在加载论文</p> : <PaperList papers={papers} />}
        </section>
        <AskEntryPanel />
      </div>
    </AppShell>
  );
}
```

- [ ] **Step 8: Run unit, E2E, and build**

Run:

```bash
cd main/frontend
npm test -- --run src/tests/upload-validation.test.ts
npm run test:e2e -- knowledge-base-workbench.spec.ts
npm run build
```

Expected: unit test passes, `FE-E2E-003` passes, `PAPER-E2E-001` passes, build succeeds.

- [ ] **Step 9: Commit**

```bash
git add main/frontend/src/lib/upload-validation.ts main/frontend/src/components/paper main/frontend/src/components/qa main/frontend/src/app/knowledge-bases/[id] main/frontend/src/tests/upload-validation.test.ts main/frontend/src/tests/e2e/knowledge-base-workbench.spec.ts
git commit -m "feat: add knowledge base paper workbench"
```

---

### Task 5: 预留路由、最终回归和交付检查

**Files:**
- Modify: `main/frontend/src/app/papers/page.tsx`
- Create: `main/frontend/src/app/papers/[id]/page.tsx`
- Modify: `main/frontend/src/app/admin/page.tsx`

**Interfaces:**
- Consumes: `AppShell`
- Produces: reserved, truthful states for routes outside the first MVP implementation scope

- [ ] **Step 1: Implement reserved paper and admin pages**

Replace `main/frontend/src/app/papers/page.tsx`:

```tsx
import { AppShell } from "@/components/app/AppShell";

export default function PapersPage() {
  return (
    <AppShell title="论文" eyebrow="Papers">
      <section className="panel">
        <h2>论文入口</h2>
        <p>第一版请从具体知识库进入论文列表。全局论文检索会在论文详情和筛选 API 完成后接入。</p>
      </section>
    </AppShell>
  );
}
```

Create `main/frontend/src/app/papers/[id]/page.tsx`:

```tsx
import { AppShell } from "@/components/app/AppShell";

export default function PaperDetailPage() {
  return (
    <AppShell title="论文详情" eyebrow="Paper detail">
      <section className="panel">
        <h2>论文详情未接入</h2>
        <p>PDF 查看器、阅读卡片和引用高亮会在论文详情 API 与解析产物 API 准备好后接入。</p>
      </section>
    </AppShell>
  );
}
```

Replace `main/frontend/src/app/admin/page.tsx`:

```tsx
import { AppShell } from "@/components/app/AppShell";

export default function AdminPage() {
  return (
    <AppShell title="后台管理" eyebrow="Admin">
      <section className="panel">
        <h2>后台管理未接入</h2>
        <p>用户、白名单、用量、失败日志和内置库维护会在 Admin API 完成后接入。</p>
      </section>
    </AppShell>
  );
}
```

- [ ] **Step 2: Run full frontend checks**

Run:

```bash
cd main/frontend
npm test -- --run
npm run test:e2e
npm run build
```

Expected: all Vitest tests pass, all Playwright E2E tests pass, Next build succeeds.

- [ ] **Step 3: Verify TDD mapping**

Confirm these IDs are covered by tests or implemented surfaces:

- `AUTH-E2E-001`: `src/tests/e2e/auth.spec.ts`
- `FE-E2E-001`: `src/tests/e2e/knowledge-bases.spec.ts`
- `FE-E2E-002`: `src/tests/e2e/knowledge-bases.spec.ts`
- `FE-E2E-003`: `src/tests/e2e/knowledge-base-workbench.spec.ts`
- `PAPER-E2E-001`: `src/tests/e2e/knowledge-base-workbench.spec.ts`
- `FE-UNIT-002`: `src/tests/upload-validation.test.ts`

- [ ] **Step 4: Commit**

```bash
git add main/frontend/src/app/papers main/frontend/src/app/admin/page.tsx
git commit -m "feat: add reserved frontend routes"
```

- [ ] **Step 5: Final status note**

Record in the final implementation response:

- The first authenticated route is `/knowledge-bases`.
- The MVP flow supports login, list/create knowledge bases, workbench paper list, upload validation, upload, and processing status.
- QA, citation, graph, and admin remain explicit not-ready surfaces rather than mocked completed features.
- Include any test command that could not run and the exact reason.

---

## Self-Review

### Spec Coverage

- 登录：Task 2 covers `/login` and `AUTH-E2E-001`.
- 我的研究库：Task 3 covers `/knowledge-bases`, list, empty state, create flow, `FE-E2E-001`, and `FE-E2E-002`.
- 知识库工作台：Task 4 covers `/knowledge-bases/[id]`, upload panel, paper list, status badge, QA entry, `FE-E2E-003`, and `PAPER-E2E-001`.
- 上传校验：Task 4 covers non-PDF blocking and copyright confirmation UI, with `FE-UNIT-002`.
- 预留路由：Task 5 covers `/papers/[id]`, `/papers`, and `/admin` truthful not-ready states.
- 非目标：Task 5 explicitly keeps QA answers, citations, graph, admin workflows, PDF rendering, and WebSocket outside first implementation.

### 未决标记扫描

The plan avoids unfinished markers and unspecified implementation steps. Every task has exact files, concrete interfaces, test commands, and expected outcomes.

### Type Consistency

- `Id`, `KnowledgeBase`, `Paper`, and response types are defined in Task 1 and reused by later tasks.
- API function names in tasks match Task 1 exactly: `login`, `listKnowledgeBases`, `createKnowledgeBase`, `listPapers`, `uploadPaper`.
- Status values match the design spec: `PROCESSING`, `PARSED`, `FAILED`.
