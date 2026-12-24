import { expect, type Page } from "@playwright/test";
import { login, skipOnboarding } from "@editor/tests/helpers/login";
import type { AppConfig } from "@editor/types/appConfig";

/** The CSRF token for a direct call. `page.request` already sends the session cookie. */
export async function liveApiHeaders(
  page: Page,
): Promise<Record<string, string>> {
  const token = (await page.context().cookies()).find(
    (cookie) => cookie.name === "XSRF-TOKEN",
  );
  return token ? { "X-XSRF-TOKEN": token.value } : {};
}

/** Signs in when the server requires it. */
export async function loadLiveAppConfig(page: Page): Promise<AppConfig> {
  await skipOnboarding(page);
  const response = await page.request.get("/api/v1/config/app-config");
  expect(response.ok(), `App config returned HTTP ${response.status()}`).toBe(
    true,
  );
  const config: AppConfig = await response.json();
  if (config.enableLogin) await login(page);
  return config;
}
