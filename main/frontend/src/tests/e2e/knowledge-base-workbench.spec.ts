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
          { id: 4001, originalFilename: "attention.pdf", status: "PARSED", fileSize: 128, createdAt: "2026-07-18T06:00:00Z" },
          { id: 4002, originalFilename: "rag.pdf", status: "PROCESSING", fileSize: 256, createdAt: "2026-07-18T06:10:00Z" },
        ],
        total: 2,
      }),
    });
  });

  await page.goto("/knowledge-bases/3001");

  await expect(page.getByRole("heading", { name: "知识库工作台" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "上传 PDF" })).toBeVisible();
  await expect(page.getByText("attention.pdf")).toBeVisible();
  await expect(page.getByText("已解析")).toBeVisible();
  await expect(page.getByText("解析中", { exact: true })).toBeVisible();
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
        list: uploaded ? [{ id: 4003, originalFilename: "new-paper.pdf", status: "PROCESSING", fileSize: 12 }] : [],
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
  await expect(page.getByText("解析中", { exact: true })).toBeVisible();
});
