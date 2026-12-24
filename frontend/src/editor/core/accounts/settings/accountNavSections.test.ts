import type { TFunction } from "i18next";
import { describe, expect, it } from "vitest";
import { createAccountNavSections } from "@editor/accounts/settings/accountNavSections";

const t = ((key: string) => key) as unknown as TFunction;
const keysFor = (isAdmin: boolean) =>
  createAccountNavSections(t, isAdmin).flatMap((section) =>
    section.items.map((item) => item.key),
  );

describe("createAccountNavSections", () => {
  it("keeps administration away from members", () => {
    expect(keysFor(false)).toEqual(["account", "spaces"]);
    expect(keysFor(true)).toEqual(["account", "spaces", "people", "audit"]);
  });
});
