import { test, expect } from "@editor/tests/helpers/test-base";
import type { AccountsStatus } from "@editor/accounts/api/types";
import { login } from "@editor/tests/helpers/login";

/** Runs once before the live suite, so an unusable server fails here rather than in every spec. */
test("the live server accepts the suite's administrator", async ({
  page,
  request,
}) => {
  const config = await request.get("/api/v1/config/app-config");
  expect(config.ok()).toBe(true);
  test.skip(!(await config.json()).enableLogin, "sign-in is off");

  const status: AccountsStatus = await (
    await request.get("/api/v1/accounts/status")
  ).json();
  expect(
    status.setupRequired,
    "start the server with security.initialLogin set to the suite's account",
  ).toBe(false);
  await login(page);
});
