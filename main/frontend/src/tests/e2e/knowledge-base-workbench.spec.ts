import { expect, test } from "@playwright/test";

const ACTIVE_ACCESS_TOKEN = [
  "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9",
  "eyJleHAiOjQxMDI0NDQ4MDB9",
  "signature",
].join(".");

test.beforeEach(async ({ page }) => {
  await page.addInitScript((token) => localStorage.setItem("paperx.accessToken", token), ACTIVE_ACCESS_TOKEN);
  await page.route("**/api/v1/knowledge-bases", (route) => route.fulfill({
    status: 200,
    contentType: "application/json",
    body: JSON.stringify({ list: [{ id: 3001, name: "注意力机制", researchArea: "NLP", description: "", tags: ["Transformer"], visibility: "PRIVATE", domain: "computer-science" }], total: 1 }),
  }));
  await page.route("**/api/v1/knowledge-bases/3001/stats", (route) => route.fulfill({
    status: 200,
    contentType: "application/json",
    body: JSON.stringify({ papersTotal: 2, papersParsed: 1, papersProcessing: 1, papersFailed: 0, qaSessionsTotal: 0 }),
  }));
});

test("FE-E2E-003 知识库详情展示论文列表、上传、统计和问答入口", async ({ page }) => {
  await page.route("**/api/v1/knowledge-bases/3001/papers", (route) => route.fulfill({
    status: 200,
    contentType: "application/json",
    body: JSON.stringify({
      list: [
        { id: 4001, originalFilename: "attention.pdf", status: "PARSED", fileSize: 0, pageCount: 15, createdAt: "2026-07-18T06:00:00Z" },
        { id: 4002, originalFilename: "rag.pdf", status: "PROCESSING", fileSize: 256, createdAt: "2026-07-18T06:10:00Z" },
      ],
      total: 2,
    }),
  }));

  await page.goto("/knowledge-bases/3001");

  await expect(page.getByRole("heading", { name: "注意力机制" })).toBeVisible();
  await expect(page.getByRole("button", { name: "上传 PDF" })).toBeVisible();
  await expect(page.getByRole("link", { name: "attention.pdf" })).toBeVisible();
  await expect(page.getByText("已解析", { exact: true }).first()).toBeVisible();
  await expect(page.getByText("解析中", { exact: true }).first()).toBeVisible();
  await expect(page.getByRole("button", { name: "用这个知识库提问" })).toBeVisible();
  await expect(page.getByRole("button", { name: "论文", exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "统计", exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "问答", exact: true })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "图谱", exact: true })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "PDF 在线预览" })).toBeVisible();
  await expect(page.getByRole("button", { name: /PDF 翻译.*即将上线/ })).toBeDisabled();
  await expect(page.getByRole("button", { name: /AI 精读.*即将上线/ })).toBeDisabled();
  await expect(page.getByRole("button", { name: "用此知识库提问" })).toHaveCount(0);
});

test("PAPER-E2E-001 uploads, polls to a terminal status, and does not overlap requests", async ({ page }) => {
  test.setTimeout(20_000);
  let uploaded = false;
  let getRequests = 0;
  let activeGets = 0;
  let maxConcurrentGets = 0;

  await page.route("**/api/v1/knowledge-bases/3001/papers", async (route) => {
    if (route.request().method() === "POST") {
      uploaded = true;
      await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify({ paperId: 4003, parseTaskId: 5003, status: "PROCESSING" }) });
      return;
    }
    getRequests += 1;
    activeGets += 1;
    maxConcurrentGets = Math.max(maxConcurrentGets, activeGets);
    await route.fulfill({
      status: 200,
      contentType: "application/json",
      body: JSON.stringify({ list: uploaded ? [{ id: 4003, originalFilename: "new-paper.pdf", status: getRequests >= 3 ? "PARSED" : "PROCESSING", fileSize: 12 }] : [], total: uploaded ? 1 : 0 }),
    });
    activeGets -= 1;
  });

  await page.goto("/knowledge-bases/3001");
  await page.getByLabel("选择 PDF").setInputFiles({ name: "new-paper.pdf", mimeType: "application/pdf", buffer: Buffer.from("%PDF-1.7") });
  await page.getByLabel("我确认有权上传并解析该 PDF").check();
  await page.getByRole("button", { name: "上传 PDF", exact: true }).click();

  await expect(page.getByRole("link", { name: "new-paper.pdf" })).toBeVisible();
  await expect.poll(() => getRequests, { timeout: 15_000 }).toBeGreaterThanOrEqual(3);
  await expect(page.getByText("已解析", { exact: true }).first()).toBeVisible();
  expect(maxConcurrentGets).toBeLessThanOrEqual(1);
});

test("PAPER-E2E-003 blocks a non-PDF file before POST", async ({ page }) => {
  let postRequests = 0;
  await page.route("**/api/v1/knowledge-bases/3001/papers", async (route) => {
    if (route.request().method() === "POST") postRequests += 1;
    await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify({ list: [], total: 0 }) });
  });
  await page.goto("/knowledge-bases/3001");
  await page.getByLabel("选择 PDF").setInputFiles({ name: "notes.docx", mimeType: "application/vnd.openxmlformats-officedocument.wordprocessingml.document", buffer: Buffer.from("not a PDF") });
  await expect(page.getByText("只能上传 PDF 文件")).toBeVisible();
  expect(postRequests).toBe(0);
});

test("PAPER-E2E-004 blocks upload without copyright confirmation before POST", async ({ page }) => {
  let postRequests = 0;
  await page.route("**/api/v1/knowledge-bases/3001/papers", async (route) => {
    if (route.request().method() === "POST") postRequests += 1;
    await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify({ list: [], total: 0 }) });
  });
  await page.goto("/knowledge-bases/3001");
  await page.getByLabel("选择 PDF").setInputFiles({ name: "paper.pdf", mimeType: "application/pdf", buffer: Buffer.from("%PDF-1.7") });
  await page.getByRole("button", { name: "上传 PDF", exact: true }).click();
  await expect(page.getByText("请先确认版权声明")).toBeVisible();
  expect(postRequests).toBe(0);
});

test("PAPER-E2E-005 preserves upload retry state and backend error code", async ({ page }) => {
  await page.route("**/api/v1/knowledge-bases/3001/papers", async (route) => {
    if (route.request().method() === "POST") {
      await route.fulfill({ status: 422, contentType: "application/json", body: JSON.stringify({ code: "PAPER_TOO_LARGE", message: "File exceeds the limit" }) });
      return;
    }
    await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify({ list: [], total: 0 }) });
  });
  await page.goto("/knowledge-bases/3001");
  const fileInput = page.getByLabel("选择 PDF");
  const copyrightCheckbox = page.getByLabel("我确认有权上传并解析该 PDF");
  await fileInput.setInputFiles({ name: "retry.pdf", mimeType: "application/pdf", buffer: Buffer.from("%PDF-1.7") });
  await copyrightCheckbox.check();
  await page.getByRole("button", { name: "上传 PDF", exact: true }).click();
  await expect(page.getByText("PAPER_TOO_LARGE")).toBeVisible();
  await expect(fileInput).toHaveValue(/retry\.pdf$/);
  await expect(copyrightCheckbox).toBeChecked();
});

test("paper upload succeeds when its refresh fails and clears the native file input", async ({ page }) => {
  let getRequests = 0;
  await page.route("**/api/v1/knowledge-bases/3001/papers", async (route) => {
    if (route.request().method() === "POST") {
      await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify({ paperId: 4003, parseTaskId: 5003, status: "PROCESSING" }) });
      return;
    }
    getRequests += 1;
    await route.fulfill(getRequests === 1
      ? { status: 200, contentType: "application/json", body: JSON.stringify({ list: [], total: 0 }) }
      : { status: 503, contentType: "application/json", body: JSON.stringify({ code: "PAPER_REFRESH_UNAVAILABLE" }) });
  });
  await page.goto("/knowledge-bases/3001");
  const fileInput = page.getByLabel("选择 PDF");
  await fileInput.setInputFiles({ name: "uploaded.pdf", mimeType: "application/pdf", buffer: Buffer.from("%PDF-1.7") });
  await page.getByLabel("我确认有权上传并解析该 PDF").check();
  await page.getByRole("button", { name: "上传 PDF", exact: true }).click();
  await expect(page.getByText("PAPER_REFRESH_UNAVAILABLE")).toBeVisible();
  await expect(fileInput).toHaveValue("");
  await expect(page.getByLabel("我确认有权上传并解析该 PDF")).toHaveCount(0);
});
