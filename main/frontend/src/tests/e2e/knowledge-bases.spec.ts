import { expect, test } from "@playwright/test";

const ACTIVE_ACCESS_TOKEN = [
  "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9",
  "eyJleHAiOjQxMDI0NDQ4MDB9",
  "signature",
].join(".");

test.beforeEach(async ({ page }) => {
  await page.addInitScript((token) => {
    window.localStorage.setItem("paperx.accessToken", token);
  }, ACTIVE_ACCESS_TOKEN);
  await page.route(/\/api\/v1\/knowledge-bases\/\d+\/stats$/, (route) => route.fulfill({
    status: 200,
    contentType: "application/json",
    body: JSON.stringify({
      papersTotal: 0,
      papersParsed: 0,
      papersParsing: 0,
      papersFailed: 0,
      parseSuccessRate: 0,
      qaSessionsTotal: 0,
      retrievalHits7d: 0,
      citationHitRate7d: 0,
    }),
  }));
});

test("FE-E2E-001 只展示当前用户自己的知识库", async ({ page }) => {
  await page.route("**/api/v1/knowledge-bases", async (route) => {
    expect(route.request().headers()["authorization"]).toBe(`Bearer ${ACTIVE_ACCESS_TOKEN}`);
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
    expect(route.request().headers()["authorization"]).toBe(`Bearer ${ACTIVE_ACCESS_TOKEN}`);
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

test("knowledge-base create failure preserves form values and displays the backend error code", async ({ page }) => {
  const pageErrors: Error[] = [];
  page.on("pageerror", (error) => pageErrors.push(error));

  await page.route("**/api/v1/knowledge-bases", async (route) => {
    if (route.request().method() === "POST") {
      await route.fulfill({
        status: 409,
        contentType: "application/json",
        body: JSON.stringify({ code: "KB_NAME_CONFLICT", message: "知识库名称已存在" }),
      });
      return;
    }

    await route.fulfill({
      status: 200,
      contentType: "application/json",
      body: JSON.stringify({ list: [], total: 0 }),
    });
  });

  await page.goto("/knowledge-bases");
  await page.getByRole("button", { name: "创建知识库" }).click();
  await page.getByLabel("名称").fill("重复知识库");
  await page.getByLabel("研究方向").fill("NLP");
  await page.getByLabel("描述").fill("用于验证失败保留表单内容");
  await page.getByLabel("标签").fill("rag, eval");
  await page.getByRole("button", { name: "保存知识库" }).click();

  await expect(page.getByText("创建失败：KB_NAME_CONFLICT")).toBeVisible();
  await expect(page.getByLabel("名称")).toHaveValue("重复知识库");
  await expect(page.getByLabel("研究方向")).toHaveValue("NLP");
  await expect(page.getByLabel("描述")).toHaveValue("用于验证失败保留表单内容");
  await expect(page.getByLabel("标签")).toHaveValue("rag, eval");
  expect(pageErrors).toEqual([]);
});

test("knowledge-base creation succeeds when its refresh fails", async ({ page }) => {
  let getRequests = 0;

  await page.route("**/api/v1/knowledge-bases", async (route) => {
    expect(route.request().headers()["authorization"]).toBe(`Bearer ${ACTIVE_ACCESS_TOKEN}`);
    if (route.request().method() === "POST") {
      await route.fulfill({
        status: 200,
        contentType: "application/json",
        body: JSON.stringify({ knowledgeBase: { id: 3003 } }),
      });
      return;
    }

    getRequests += 1;
    await route.fulfill(
      getRequests === 1
        ? { status: 200, contentType: "application/json", body: JSON.stringify({ list: [], total: 0 }) }
        : { status: 503, contentType: "application/json", body: JSON.stringify({ code: "KB_REFRESH_UNAVAILABLE" }) },
    );
  });

  await page.goto("/knowledge-bases");
  await page.getByRole("button", { name: "创建知识库" }).click();
  await page.getByLabel("名称").fill("刷新失败仍已创建");
  await page.getByLabel("研究方向").fill("NLP");
  await page.getByLabel("描述").fill("创建请求已成功");
  await page.getByRole("button", { name: "保存知识库" }).click();

  await expect(page.getByText("KB_REFRESH_UNAVAILABLE")).toBeVisible();
  await expect(page.locator("form")).toHaveCount(0);
});
