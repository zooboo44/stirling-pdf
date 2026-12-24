// @vitest-environment jsdom
import { afterEach, describe, expect, it } from "vitest";
import {
  forgetReturnPath,
  rememberedReturnPath,
  rememberReturnPath,
  safeReturnPath,
} from "@editor/accounts/session/returnPath";

afterEach(forgetReturnPath);

describe("safeReturnPath", () => {
  it.each(["/", "/merge", "/settings/people?tab=1#row", "/a//b"])(
    "keeps %s",
    (path) => expect(safeReturnPath(path)).toBe(path),
  );

  it.each([
    "https://evil.test/",
    "//evil.test",
    "/\\evil.test",
    "/\t/evil.test",
    "/\n/evil.test",
    "/.//evil.test",
    "javascript:alert(1)",
    "merge",
    "",
    null,
    undefined,
  ])("refuses %j", (path) => expect(safeReturnPath(path)).toBeNull());

  it.each(["/login", "/login?from=/x", "/oauth2/authorization/x", "/api/v1/x"])(
    "refuses %s, which is not a page to come back to",
    (path) => expect(safeReturnPath(path)).toBeNull(),
  );

  it("does not mistake a longer name for a blocked route", () => {
    expect(safeReturnPath("/login-history")).toBe("/login-history");
  });
});

describe("the remembered path", () => {
  it("survives until it is forgotten", () => {
    rememberReturnPath("/merge?x=1");
    expect(rememberedReturnPath()).toBe("/merge?x=1");
    forgetReturnPath();
    expect(rememberedReturnPath()).toBeNull();
  });

  it("is checked again when read, since anything may have written it", () => {
    window.sessionStorage.setItem("accounts.returnPath", "//evil.test");
    expect(rememberedReturnPath()).toBeNull();
  });

  it("is replaced by nothing when the new path is unsafe", () => {
    rememberReturnPath("/merge");
    rememberReturnPath("//evil.test");
    expect(rememberedReturnPath()).toBeNull();
  });
});
