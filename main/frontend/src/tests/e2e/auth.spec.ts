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
