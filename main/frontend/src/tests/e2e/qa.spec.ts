import { expect, test, type Page, type Route } from "@playwright/test";

const ACTIVE_ACCESS_TOKEN = [
  "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9",
  "eyJleHAiOjQxMDI0NDQ4MDB9",
  "signature",
].join(".");

const knowledgeBase = { id: 3001, name: "注意力机制", researchArea: "NLP", description: "", tags: ["Transformer"], visibility: "PRIVATE", domain: "computer-science" };
const citation = {
  citationId: 6301,
  label: "C1",
  paperId: 4001,
  paperTitle: "attention.pdf",
  paragraphId: 7001,
  pageNo: 3,
  quoteText: "Attention uses scaled dot products.",
  supportClaim: "The method uses scaled attention.",
};

async function fulfill(route: Route, body: unknown) {
  await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(body) });
}

test.beforeEach(async ({ page }) => {
  await page.addInitScript((token) => localStorage.setItem("paperx.accessToken", token), ACTIVE_ACCESS_TOKEN);
  await page.route("**/api/v1/knowledge-bases", (route) => fulfill(route, { list: [knowledgeBase], total: 1 }));
});

async function routeEmptySessions(page: Page) {
  await page.route("**/api/v1/knowledge-bases/3001/qa/sessions", (route) => {
    if (route.request().method() === "POST") return fulfill(route, { sessionId: 6101 });
    return fulfill(route, { list: [], total: 0 });
  });
}

test("QA-E2E-001 creates the first session, asks, then restores the persisted grounded answer", async ({ page }) => {
  await routeEmptySessions(page);
  await page.route("**/api/v1/qa/sessions/6101/messages", (route) => fulfill(route, {
    messageId: 6202, status: "ANSWERED", answer: "Transformer 使用缩放注意力。[C1]", citations: [citation], evidenceLevel: "MEDIUM", retrievedPapers: [], uncertainty: null, errorCode: null, missingEvidence: [], suggestedPaperDirections: [],
  }));
  await page.route("**/api/v1/qa/sessions/6101", (route) => fulfill(route, {
    session: { sessionId: 6101, knowledgeBaseId: 3001, title: "Transformer 如何工作？", createdAt: "2026-07-21T00:00:00Z", updatedAt: "2026-07-21T00:01:00Z" },
    messages: [
      { messageId: 6201, role: "USER", content: "Transformer 如何工作？", answerMode: null, evidenceLevel: null, status: "SUCCEEDED", errorCode: null, uncertainty: null, missingEvidence: [], suggestedPaperDirections: [], createdAt: "2026-07-21T00:00:00Z", citations: [] },
      { messageId: 6202, role: "ASSISTANT", content: "Transformer 使用缩放注意力。[C1]", answerMode: "concise", evidenceLevel: "MEDIUM", status: "SUCCEEDED", errorCode: null, uncertainty: null, missingEvidence: [], suggestedPaperDirections: [], createdAt: "2026-07-21T00:01:00Z", citations: [citation] },
    ],
  }));

  await page.goto("/ai-chat?kbId=3001");
  await page.getByLabel("研究问题").fill("Transformer 如何工作？");
  await page.getByRole("button", { name: "发送问题" }).click();

  await expect(page.getByText("Transformer 使用缩放注意力。[C1]")).toBeVisible();
  await expect(page.getByText("MEDIUM · 中等证据")).toBeVisible();
  await expect(page.getByRole("heading", { name: "attention.pdf" })).toBeVisible();
});

test("FE-E2E-005 forwards table_compare and disables duplicate sends", async ({ page }) => {
  await routeEmptySessions(page);
  let captureRequestBody!: (body: unknown) => void;
  const requestBody = new Promise<unknown>((resolve) => (captureRequestBody = resolve));
  let resolveRequest!: () => void;
  const pending = new Promise<void>((resolve) => (resolveRequest = resolve));
  await page.route("**/api/v1/qa/sessions/6101/messages", async (route) => {
    captureRequestBody(route.request().postDataJSON());
    await pending;
    await fulfill(route, { messageId: 6202, status: "REFUSED", answer: "证据不足", citations: [], evidenceLevel: null, retrievedPapers: [], uncertainty: "证据不足", errorCode: "QA_EVIDENCE_NOT_FOUND", missingEvidence: [], suggestedPaperDirections: [] });
  });
  await page.route("**/api/v1/qa/sessions/6101", (route) => fulfill(route, { session: { sessionId: 6101, knowledgeBaseId: 3001, title: "比较", createdAt: "2026-07-21T00:00:00Z", updatedAt: "2026-07-21T00:00:00Z" }, messages: [] }));

  await page.goto("/ai-chat?kbId=3001");
  await page.getByLabel("回答模式").selectOption("table_compare");
  await page.getByLabel("研究问题").fill("比较这些方法");
  await page.getByRole("button", { name: "发送问题" }).click();

  try {
    await expect(page.getByRole("button", { name: "发送问题" })).toBeDisabled();
    expect(await requestBody).toEqual({ question: "比较这些方法", answerMode: "table_compare" });
  } finally {
    resolveRequest();
  }
});

test("FE-E2E-006 opens an older session and restores refusal history", async ({ page }) => {
  await page.route("**/api/v1/knowledge-bases/3001/qa/sessions", (route) => fulfill(route, {
    list: [
      { sessionId: 6102, knowledgeBaseId: 3001, title: "最近会话", createdAt: "2026-07-21T02:00:00Z", updatedAt: "2026-07-21T02:00:00Z" },
      { sessionId: 6101, knowledgeBaseId: 3001, title: "早期证据问题", createdAt: "2026-07-20T00:00:00Z", updatedAt: "2026-07-20T00:00:00Z" },
    ], total: 2,
  }));
  await page.route("**/api/v1/qa/sessions/*", (route) => {
    const id = Number(route.request().url().split("/").at(-1));
    return fulfill(route, {
      session: { sessionId: id, knowledgeBaseId: 3001, title: id === 6101 ? "早期证据问题" : "最近会话", createdAt: "2026-07-20T00:00:00Z", updatedAt: "2026-07-20T00:00:00Z" },
      messages: id === 6101 ? [
        { messageId: 6201, role: "USER", content: "有直接证据吗？", answerMode: null, evidenceLevel: null, status: "SUCCEEDED", errorCode: null, uncertainty: null, missingEvidence: [], suggestedPaperDirections: [], createdAt: "2026-07-20T00:00:00Z", citations: [] },
        { messageId: 6202, role: "ASSISTANT", content: "当前个人知识库没有足够证据支持该问题。", answerMode: "concise", evidenceLevel: null, status: "REFUSED", errorCode: "QA_EVIDENCE_NOT_FOUND", uncertainty: "无法形成可靠结论。", missingEvidence: ["直接实验"], suggestedPaperDirections: ["补充实验论文"], createdAt: "2026-07-20T00:01:00Z", citations: [] },
      ] : [],
    });
  });

  await page.goto("/ai-chat?kbId=3001");
  await page.getByRole("button", { name: /早期证据问题/ }).click();
  await expect(page.getByText("有直接证据吗？")).toBeVisible();
  await expect(page.getByText("证据不足，未生成结论")).toBeVisible();
  await expect(page.getByText("当前个人知识库没有足够证据支持该问题。")).toBeVisible();
});

test("CITE-E2E-001 citation evidence links to the exact PDF location", async ({ page }) => {
  await page.route("**/api/v1/knowledge-bases/3001/qa/sessions", (route) => fulfill(route, { list: [{ sessionId: 6101, knowledgeBaseId: 3001, title: "引用会话", createdAt: "2026-07-21T00:00:00Z", updatedAt: "2026-07-21T00:00:00Z" }], total: 1 }));
  await page.route("**/api/v1/qa/sessions/6101", (route) => fulfill(route, {
    session: { sessionId: 6101, knowledgeBaseId: 3001, title: "引用会话", createdAt: "2026-07-21T00:00:00Z", updatedAt: "2026-07-21T00:00:00Z" },
    messages: [
      { messageId: 6201, role: "USER", content: "注意力如何缩放？", answerMode: null, evidenceLevel: null, status: "SUCCEEDED", errorCode: null, uncertainty: null, missingEvidence: [], suggestedPaperDirections: [], createdAt: "2026-07-21T00:00:00Z", citations: [] },
      { messageId: 6202, role: "ASSISTANT", content: "缩放点积。[C1]", answerMode: "concise", evidenceLevel: "MEDIUM", status: "SUCCEEDED", errorCode: null, uncertainty: null, missingEvidence: [], suggestedPaperDirections: [], createdAt: "2026-07-21T00:01:00Z", citations: [citation] },
    ],
  }));

  await page.goto("/ai-chat?kbId=3001");
  await expect(page.getByRole("link", { name: "跳转到 PDF" })).toHaveAttribute("href", "/papers/4001?page=3&paragraphId=7001&citationId=6301");
});
