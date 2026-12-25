import { expect, test } from "@playwright/test";

test.describe("TownPet shell parity", () => {
  test("home preserves primary acquisition journeys", async ({ page }) => {
    await page.goto("/");
    await expect(page).toHaveTitle("TownPet | 우리 동네 반려생활 정보");
    await expect(page.getByRole("heading", { name: "최신글" })).toBeVisible();
    await expect(page.getByRole("navigation", { name: "게시판", exact: true })).toBeVisible();
    await expect(page.getByTestId("header-login-link-home")).toHaveAttribute("href", "/login");
    await expect(page.getByRole("link", { name: "TownPet 홈으로 이동", exact: true })).toBeVisible();
  });

  test("mobile shell keeps the topic row usable", async ({ page }) => {
    await page.goto("/");
    await expect(page.getByRole("heading", { name: "최신글" })).toBeVisible();
    await expect(page.getByRole("navigation", { name: "게시판", exact: true })).toBeVisible();
  });
});
