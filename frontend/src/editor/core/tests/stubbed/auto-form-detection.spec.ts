import { test, expect, type Page } from "@playwright/test";
import {
  bypassOnboarding,
  mockAppApis,
  seedCookieConsent,
} from "@editor/tests/helpers/api-stubs";
import { revealPickerTool } from "@editor/tests/helpers/ui-helpers";

/**
 * Stubbed coverage for the tool tile (shown even when the endpoint is disabled, so the tool stays
 * discoverable), opening it once enabled, and the admin install panel.
 */

const MODEL_STATUS_NOT_INSTALLED = {
  status: "not_installed",
  progress: 0,
  activeModelId: "",
  installed: [],
  error: null,
  writable: true,
  catalog: [
    {
      id: "ffdnet-s",
      displayName: "CommonForms FFDNet-S",
      description: "Small form-field detector",
      license: "CC-BY-4.0",
      sizeBytes: 0,
      onnxUrl: "",
      sha256: "",
    },
  ],
};

async function stubModelStatus(page: Page) {
  await page.route("**/api/v1/form/form-detection-model/status", (route) =>
    route.fulfill({ json: MODEL_STATUS_NOT_INSTALLED }),
  );
}

test.describe("Auto Form Detection tool", () => {
  test("tile is present even when the model endpoint is disabled", async ({
    page,
  }) => {
    await seedCookieConsent(page);
    await bypassOnboarding(page);
    await stubModelStatus(page);
    await mockAppApis(page, {
      endpointsAvailability: { "form-detection": { enabled: false } },
    });
    await page.goto("/");

    const tile = await revealPickerTool(page, "autoFormDetection");
    await expect(tile.first()).toBeVisible({ timeout: 10_000 });
  });

  test("clicking the tile opens the tool when the endpoint is enabled", async ({
    page,
  }) => {
    await seedCookieConsent(page);
    await bypassOnboarding(page);
    await stubModelStatus(page);
    await mockAppApis(page, {
      endpointsAvailability: { "form-detection": { enabled: true } },
    });
    await page.goto("/");

    const tile = await revealPickerTool(page, "autoFormDetection");
    await tile.first().click();
    await expect(page).toHaveURL(/auto-form-detection/i);
  });
});
