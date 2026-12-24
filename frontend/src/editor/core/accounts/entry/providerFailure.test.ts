import type { TFunction } from "i18next";
import { describe, expect, it } from "vitest";
import { providerFailure } from "@editor/accounts/entry/providerFailure";

const t = ((key: string) => key) as unknown as TFunction;

describe("providerFailure", () => {
  it.each([
    ["registration_blocked", "accounts.signIn.failure.noAccount"],
    ["username_taken", "accounts.signIn.failure.taken"],
    ["username_reserved", "accounts.signIn.failure.name"],
    ["sign_in_failed", "accounts.signIn.providerFailed"],
    ["<b>anything</b>", "accounts.signIn.providerFailed"],
    [null, "accounts.signIn.providerFailed"],
  ])("%s", (code, key) => {
    expect(providerFailure(code, t)).toBe(key);
  });
});
