import { test, expect } from "@editor/tests/helpers/stub-test-base";
import type { Page } from "@playwright/test";

const SHORTCUTS = [
  { label: "Appearance", anchor: "appearance" },
  { label: "Keyboard Shortcuts", anchor: "hotkeys" },
];

const CASES = [
  { name: "sign-in off", stubOptions: { enableLogin: false }, signOut: false },
  { name: "member", stubOptions: { enableLogin: true }, signOut: true },
  {
    name: "administrator",
    stubOptions: { enableLogin: true, account: { role: "ADMIN" as const } },
    signOut: true,
  },
];

async function openMenu(page: Page) {
  await page.locator('[data-testid="config-button"]').first().click();
  const menu = page.getByRole("menu");
  await expect(menu).toBeVisible();
  return menu;
}

for (const c of CASES) {
  test.describe(c.name, () => {
    test.use({ stubOptions: c.stubOptions });

    test("menu lists exactly what this session offers", async ({ page }) => {
      const menu = await openMenu(page);
      const labels = await menu.getByRole("menuitem").allInnerTexts();
      expect(labels.map((l) => l.trim())).toEqual([
        "Settings",
        ...SHORTCUTS.map((s) => s.label),
        ...(c.signOut ? ["Log out"] : []),
      ]);
    });

    for (const shortcut of SHORTCUTS) {
      test(`${shortcut.label} opens its own enabled settings page`, async ({
        page,
      }) => {
        const menu = await openMenu(page);
        await menu
          .getByRole("menuitem", { name: shortcut.label, exact: true })
          .click();
        await expect(page).toHaveURL(/\/settings\/general(#.*)?$/);
        const current = page.locator(
          '.modal-nav-item[data-tour="admin-general-nav"]',
        );
        await expect(current).toHaveAttribute("aria-current", "page");
        await expect(current).not.toHaveAttribute("aria-disabled", "true");
        const card = page.locator(`#${shortcut.anchor}`);
        await expect(card).toBeVisible();
        await expect(card).toBeInViewport();
      });
    }

    test("Settings opens an enabled page", async ({ page }) => {
      const menu = await openMenu(page);
      await menu
        .getByRole("menuitem", { name: "Settings", exact: true })
        .click();
      const current = page.locator('.modal-nav-item[aria-current="page"]');
      await expect(current).toBeVisible();
      await expect(current).not.toHaveAttribute("aria-disabled", "true");
    });
  });
}
