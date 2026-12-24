import { test, expect, type Page } from "@playwright/test";
import {
  bypassOnboarding,
  mockAppApis,
  seedCookieConsent,
} from "@editor/tests/helpers/api-stubs";

async function setUpEndpointAvailability(
  page: Page,
  overrides: Record<string, { enabled: boolean }>,
) {
  await seedCookieConsent(page);
  await bypassOnboarding(page);
  await mockAppApis(page, { endpointsAvailability: overrides });
  await page.goto("/editor");
}

test.describe("Endpoint gating", () => {
  test("disabled tool endpoint still appears in the picker (tile present)", async ({
    page,
  }) => {
    await setUpEndpointAvailability(page, {
      compress: { enabled: false },
    });

    // Even disabled endpoints render a tile in the picker — the tool
    // becomes a no-op or shows a disabled affordance once clicked.
    const compressTile = page.locator('[data-tour="tool-button-compress"]');
    await expect(compressTile.first()).toBeVisible({ timeout: 10_000 });
  });

  test("enabled tool endpoint routes to its tool page", async ({ page }) => {
    await setUpEndpointAvailability(page, {
      compress: { enabled: true },
    });
    await page.locator('[data-tour="tool-button-compress"]').first().click();
    await expect(page).toHaveURL(/\/compress/);
  });
});
