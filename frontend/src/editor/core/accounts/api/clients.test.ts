// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { accountsClient } from "@editor/accounts/api/accountsClient";
import { describeError } from "@editor/accounts/api/errors";
import { spacesClient } from "@editor/accounts/api/spacesClient";
import { onUnauthorized } from "@editor/accounts/session/unauthorized";
import { XSRF_HEADER } from "@editor/accounts/session/xsrf";
import {
  anAccount,
  installBackend,
  problem,
} from "@editor/accounts/testing/fakeBackend";
import apiClient from "@editor/services/apiClient";
import { getAuthHeaders } from "@editor/services/apiClientSetup";
import type { TFunction } from "i18next";

const t = ((key: string) => key) as unknown as TFunction;

const setCookie = (value: string) => {
  document.cookie = value;
};

beforeEach(() => setCookie("XSRF-TOKEN=token%2B1"));
afterEach(() => {
  setCookie("XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT");
});

describe("request forgery token", () => {
  it("goes out decoded on requests that change something", async () => {
    const { calls } = installBackend({
      "POST /api/v1/accounts/session": {},
      "PATCH /api/v1/accounts/me": {},
      "PUT /api/v1/spaces/s1/members/a1": {},
      "DELETE /api/v1/spaces/s1": {},
    });
    await accountsClient.signIn("ada", "pw");
    await accountsClient.updateProfile({ displayName: "Ada" });
    await spacesClient.setMemberRole("s1", "a1", "EDITOR");
    await spacesClient.remove("s1");
    expect(calls.map((call) => call.header(XSRF_HEADER))).toEqual(
      Array(4).fill("token+1"),
    );
  });

  it("follows the cookie when the server replaces it", async () => {
    const { calls } = installBackend({ "DELETE /api/v1/accounts/session": {} });
    await accountsClient.signOut();
    setCookie("XSRF-TOKEN=token2");
    await accountsClient.signOut();
    expect(calls.map((call) => call.header(XSRF_HEADER))).toEqual([
      "token+1",
      "token2",
    ]);
  });

  it("is not added to reads or sent to another server", async () => {
    const { calls } = installBackend({
      "GET /api/v1/accounts/me": { data: anAccount() },
      "POST https://elsewhere.test/hook": {},
    });
    await accountsClient.currentAccount();
    await apiClient.post("https://elsewhere.test/hook", {});
    expect(calls.map((call) => call.header(XSRF_HEADER))).toEqual([
      undefined,
      undefined,
    ]);
  });

  it("is available to raw fetch callers", async () => {
    await expect(getAuthHeaders()).resolves.toEqual({
      [XSRF_HEADER]: "token+1",
    });
    setCookie("XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT");
    await expect(getAuthHeaders()).resolves.toEqual({});
  });
});

describe("401 answers", () => {
  it("are reported while a session is being watched", async () => {
    installBackend({ "GET /api/v1/thing": { status: 401 } });
    const heard = vi.fn();
    const stop = onUnauthorized(heard);
    await expect(apiClient.get("/api/v1/thing")).rejects.toThrow("401");
    stop();
    expect(heard).toHaveBeenCalledOnce();
  });

  it("from another server say nothing about this session", async () => {
    installBackend({ "GET https://elsewhere.test/me": { status: 401 } });
    const heard = vi.fn();
    const stop = onUnauthorized(heard);
    await expect(
      apiClient.get("https://elsewhere.test/me", { skipAuthRedirect: true }),
    ).rejects.toThrow("401");
    stop();
    expect(heard).not.toHaveBeenCalled();
  });
});

describe("accounts client", () => {
  it("reads a 401 from /me as nobody signed in, and nothing else", async () => {
    const { routes } = installBackend({
      "GET /api/v1/accounts/me": problem(401, "sign_in_required"),
    });
    await expect(accountsClient.currentAccount()).resolves.toBeNull();
    routes["GET /api/v1/accounts/me"] = { status: 503 };
    await expect(accountsClient.currentAccount()).rejects.toThrow("503");
  });

  it("treats signing out of a dead session as signed out", async () => {
    const { routes } = installBackend({
      "DELETE /api/v1/accounts/session": { status: 401 },
    });
    await expect(accountsClient.signOut()).resolves.toBeUndefined();
    routes["DELETE /api/v1/accounts/session"] = { status: 500 };
    await expect(accountsClient.signOut()).rejects.toThrow("500");
  });

  it("sends only the audit filters that are filled in", async () => {
    const { calls } = installBackend({
      "GET /api/v1/accounts/audit": {
        data: { items: [], page: 2, size: 50, total: 0 },
      },
      "GET /api/v1/accounts/audit.csv": { data: new Blob(["a"]) },
    });
    await accountsClient.audit({ actor: " ada ", action: "" }, 2, 50);
    await accountsClient.auditCsv({ from: "2026-01-01T00:00:00Z" });
    expect(calls.map((call) => call.params)).toEqual([
      { actor: "ada", page: 2, size: 50 },
      { from: "2026-01-01T00:00:00Z" },
    ]);
  });

  it("escapes ids in paths", async () => {
    const { calls } = installBackend({});
    await expect(accountsClient.deleteAccount("../me")).rejects.toThrow("404");
    expect(calls[0].url).toBe("/api/v1/accounts/users/..%2Fme");
  });
});

describe("spaces client", () => {
  it("uploads a file as multipart form data", async () => {
    const { calls } = installBackend({ "POST /api/v1/spaces/s1/files": {} });
    const file = new File(["%PDF"], "plan.pdf");
    await spacesClient.uploadFile("s1", file);
    expect((calls[0].body as FormData).get("file")).toEqual(file);
  });
});

describe("describeError", () => {
  const failure = (status?: number, data?: unknown) => ({
    response: status ? { status, data } : undefined,
  });

  it("prefers the caller's wording for a code, then for a status", () => {
    const known = { last_admin: "one admin left", "409": "conflict" };
    expect(describeError(failure(409, { code: "last_admin" }), t, known)).toBe(
      "one admin left",
    );
    expect(describeError(failure(409, { code: "other" }), t, known)).toBe(
      "conflict",
    );
  });

  it("passes on the server's reason for a refusal but not for a crash", () => {
    const data = { detail: "Label is too long" };
    expect(describeError(failure(400, data), t)).toBe("Label is too long");
    expect(describeError(failure(500, data), t)).toBe(
      "accounts.errors.unexpected",
    );
  });

  it("tells an unreachable server apart", () => {
    expect(describeError(new Error("Network Error"), t)).toBe(
      "accounts.errors.unreachable",
    );
  });
});
