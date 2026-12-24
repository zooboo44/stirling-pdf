import { test, expect } from "@editor/tests/helpers/test-base";
import {
  DEFAULT_TEST_PASSWORD,
  DEFAULT_TEST_USERNAME,
  ensureCookieConsent,
  login,
} from "@editor/tests/helpers/login";

test.beforeEach(async ({ request }) => {
  const config = await request.get("/api/v1/config/app-config");
  test.skip(!(await config.json()).enableLogin, "sign-in is off");
});

test("signs in from the page that was asked for and stays on it", async ({
  page,
}) => {
  await ensureCookieConsent(page);
  await page.goto("/merge");

  const username = page.locator('input[name="username"]');
  const password = page.locator('input[name="password"]');
  const submit = page.locator('button[type="submit"]');
  await expect(username).toHaveValue("");
  await expect(submit).toBeDisabled();
  await username.fill(DEFAULT_TEST_USERNAME);
  await expect(submit).toBeDisabled();
  await password.fill(DEFAULT_TEST_PASSWORD);
  await submit.click();

  await expect(page.locator('[data-testid="config-button"]')).toBeVisible();
  await expect(page).toHaveURL(/\/merge$/);
});

test("an ended session asks for sign-in again on the same page", async ({
  page,
}) => {
  await login(page);
  await page.goto("/merge");
  await page.context().clearCookies();
  await ensureCookieConsent(page);
  await page.reload({ waitUntil: "domcontentloaded" });

  await expect(page.locator('input[name="username"]')).toBeVisible();
  await expect(page).toHaveURL(/\/merge$/);
});
