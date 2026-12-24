import { test, expect } from "@editor/tests/helpers/stub-test-base";

test.use({ autoGoto: false });

for (const path of ["/files", "/settings/general"]) {
  test(`shows cookie consent on a cold ${path} entry and remembers the choice in Editor`, async ({
    page,
    context,
  }) => {
    await context.clearCookies();
    await page.route("**/api/v1/config/app-config", (route) =>
      route.fulfill({
        json: {
          enableLogin: false,
          enableAnalytics: true,
          enablePosthog: false,
          enableScarf: false,
          languages: ["en-US"],
          defaultLocale: "en-US",
        },
      }),
    );
    await page.goto(path, { waitUntil: "domcontentloaded" });
    const banner = page.locator("#cc-main .cm");
    await expect(banner).toBeVisible();
    await banner
      .getByRole("button", { name: "No Thanks", exact: true })
      .click();
    await expect(banner).toBeHidden();
    await page.goto("/editor", { waitUntil: "domcontentloaded" });
    await page.waitForFunction(() => Boolean(window.CookieConsent));
    await expect(banner).toBeHidden();
    expect(
      (await context.cookies()).some((cookie) => cookie.name === "cc_cookie"),
    ).toBe(true);
  });
}
