import { expect, test } from "@playwright/test";

const ACTIVE_ACCESS_TOKEN = [
  "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9",
  "eyJleHAiOjQxMDI0NDQ4MDB9",
  "signature",
].join(".");

test("AppShell routes redirect to login without an access token", async ({ page }) => {
  for (const route of ["/knowledge-bases", "/knowledge-bases/3001", "/papers", "/papers/4001", "/admin"]) {
    await page.goto(route);
    await expect(page).toHaveURL(/\/login$/);
  }
});

test("an API 401 clears the access token and redirects to login", async ({ page }) => {
  await page.addInitScript((token) => {
    window.localStorage.setItem("paperx.accessToken", token);
  }, ACTIVE_ACCESS_TOKEN);
  await page.route("**/api/v1/knowledge-bases", async (route) => {
    await route.fulfill({
      status: 401,
      contentType: "application/json",
      body: JSON.stringify({ code: "AUTH_TOKEN_EXPIRED", message: "expired" }),
    });
  });

  await page.goto("/knowledge-bases");

  await expect(page).toHaveURL(/\/login$/);
  await expect.poll(() => page.evaluate(() => window.localStorage.getItem("paperx.accessToken"))).toBeNull();
});

test("AUTH-E2E-001 登录后进入我的研究库", async ({ page }) => {
  await page.route("**/api/v1/auth/login", async (route) => {
    await route.fulfill({
      status: 200,
      contentType: "application/json",
      body: JSON.stringify({
        accessToken: ACTIVE_ACCESS_TOKEN,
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
    expect(route.request().headers()["authorization"]).toBe(`Bearer ${ACTIVE_ACCESS_TOKEN}`);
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
