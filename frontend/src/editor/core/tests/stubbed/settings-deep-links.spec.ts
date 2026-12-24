import { test, expect } from "@editor/tests/helpers/stub-test-base";

/**
 * Every in-app link into settings addresses a control by its `#slug` - the
 * super search, and the buttons inside banners and cards. The link must land on
 * the control and unfold whatever card it sits in.
 */
async function openSettings(
  page: import("@playwright/test").Page,
  url: string,
) {
  await page.goto(url);
  await expect(page.locator(".settings-page")).toBeVisible({ timeout: 30_000 });
  await page.locator(".settings-card").first().waitFor({ timeout: 20_000 });
  await page.waitForTimeout(1600);
}

// The row the super search builds for "shortcut" / "keybinding".
const SHORTCUTS_SEARCH = "setting-hotkeys-search";

test("a deep link scrolls to its control", async ({ page }) => {
  await openSettings(page, `/settings/general#${SHORTCUTS_SEARCH}`);
  await expect(page.locator(`#${SHORTCUTS_SEARCH}`)).toBeInViewport();
});

test("a deep link leaves the page scrollable once it has landed", async ({
  page,
}) => {
  // The jump must fire once. Re-arming it on every render pins the reader to
  // the anchor: the scroll spy re-renders on each wheel tick, and the reader is
  // dragged back before the next one lands. The shortcut list is long enough
  // that being dragged back is a different number from being scrolled.
  await openSettings(page, `/settings/general#${SHORTCUTS_SEARCH}`);
  const scroller = page.locator(".modal-content-scroll");
  const landed = await scroller.evaluate((el) => el.scrollTop);
  for (let i = 0; i < 8; i++) {
    await page.mouse.move(700, 400);
    await page.mouse.wheel(0, 300);
    await page.waitForTimeout(150);
  }
  await page.waitForTimeout(800);
  const scrollTop = await scroller.evaluate((el) => el.scrollTop);
  expect(scrollTop).toBeGreaterThan(landed + 500);
});

test("a deep link into a collapsed card opens it", async ({ page }) => {
  // Keyboard Shortcuts ships collapsed - it renders a row per registered tool.
  await openSettings(page, "/settings/general#hotkeys");
  await expect(page.locator("#hotkeys")).toHaveAttribute(
    "aria-expanded",
    "true",
  );
});
