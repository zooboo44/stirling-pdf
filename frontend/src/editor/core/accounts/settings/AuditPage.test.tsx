// @vitest-environment jsdom
import { cleanup, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { AuditRecord } from "@editor/accounts/api/types";
import AuditPage from "@editor/accounts/settings/AuditPage";
import {
  anAccount,
  installBackend,
  type Routes,
} from "@editor/accounts/testing/fakeBackend";
import { renderAs, sessionOf } from "@editor/accounts/testing/render";
import { downloadBlob } from "@editor/utils/downloadUtils";

vi.mock("@editor/utils/downloadUtils", () => ({ downloadBlob: vi.fn() }));

const AUDIT = "GET /api/v1/accounts/audit";

function aRecord(changes: Partial<AuditRecord> = {}): AuditRecord {
  return {
    id: "r1",
    at: "2026-03-04T05:06:07Z",
    actor: "ben",
    action: "session.sign_in",
    target: null,
    outcome: "SUCCESS",
    clientIp: "192.0.2.7",
    details: null,
    ...changes,
  };
}

function show(items: AuditRecord[], total = items.length, routes: Routes = {}) {
  const backend = installBackend({
    [AUDIT]: { data: { items, page: 0, size: 50, total } },
    ...routes,
  });
  renderAs(sessionOf(anAccount({ role: "ADMIN" })), <AuditPage />);
  return backend;
}

const button = (name: string) => screen.getByRole("button", { name });

beforeEach(() => vi.mocked(downloadBlob).mockClear());
afterEach(cleanup);

describe("AuditPage", () => {
  it("names people, strangers and the server itself", async () => {
    show([
      aRecord(),
      aRecord({ id: "r2", actor: "anonymous", outcome: "FAILURE" }),
      aRecord({ id: "r3", actor: "system" }),
    ]);
    expect(await screen.findByText("ben")).toBeVisible();
    const stranger = screen.getByText("accounts.audit.nobody").closest("tr");
    expect(stranger).toHaveTextContent("accounts.audit.failure");
    expect(screen.getByText("accounts.audit.system")).toBeVisible();
  });

  it("says when nothing fits", async () => {
    show([]);
    expect(await screen.findByText("accounts.audit.emptyTitle")).toBeVisible();
    expect(button("accounts.audit.newer")).toBeDisabled();
    expect(button("accounts.audit.older")).toBeDisabled();
  });

  it.each([
    ["an object", { reason: "wrong_code" }],
    ["text", '{"reason":"wrong_code"}'],
  ])("opens details that arrive as %s", async (_, details) => {
    show([aRecord({ details })]);
    await userEvent.click(await screen.findByText("ben"));
    const dialog = await screen.findByRole("dialog");
    expect(dialog).toHaveTextContent('"reason": "wrong_code"');
  });

  it("pages through the log and starts over when the filters change", async () => {
    const { made } = show([aRecord()], 120);
    await screen.findByText("ben");
    await userEvent.click(button("accounts.audit.older"));
    await waitFor(() => expect(made(AUDIT)).toHaveLength(2));
    await waitFor(() => expect(button("accounts.audit.older")).toBeEnabled());
    await userEvent.click(button("accounts.audit.older"));
    await waitFor(() => expect(made(AUDIT)).toHaveLength(3));
    expect(button("accounts.audit.older")).toBeDisabled();

    await userEvent.type(
      screen.getByLabelText("accounts.audit.actor"),
      "ben{Enter}",
    );
    await waitFor(() => expect(made(AUDIT)).toHaveLength(4));
    expect(made(AUDIT).map((call) => call.params)).toEqual([
      { page: 0, size: 50 },
      { page: 1, size: 50 },
      { page: 2, size: 50 },
      { page: 0, size: 50, actor: "ben" },
    ]);
  });

  it("covers both chosen days in full, in the reader's time zone", async () => {
    const { made } = show([aRecord()]);
    await userEvent.type(
      screen.getByLabelText("accounts.audit.from"),
      "2026-03-04",
    );
    await userEvent.type(
      screen.getByLabelText("accounts.audit.to"),
      "2026-03-05",
    );
    await userEvent.click(button("accounts.audit.apply"));
    await waitFor(() => expect(made(AUDIT)).toHaveLength(2));
    expect(made(AUDIT)[1].params).toMatchObject({
      from: new Date(2026, 2, 4).toISOString(),
      to: new Date(2026, 2, 5, 23, 59, 59, 999).toISOString(),
    });
  });

  it("exports what is filtered, and says when that fails", async () => {
    const csv = new Blob(["at,actor"]);
    const { routes, made } = show([aRecord()], 1, {
      "GET /api/v1/accounts/audit.csv": { data: csv },
    });
    await userEvent.type(
      screen.getByLabelText("accounts.audit.action"),
      "key.created{Enter}",
    );
    await userEvent.click(button("accounts.audit.export"));
    await waitFor(() =>
      expect(downloadBlob).toHaveBeenCalledWith(csv, "audit.csv"),
    );
    expect(made("GET /api/v1/accounts/audit.csv")[0].params).toEqual({
      action: "key.created",
    });

    routes["GET /api/v1/accounts/audit.csv"] = { status: 500 };
    await userEvent.click(button("accounts.audit.export"));
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "accounts.errors.unexpected",
    );
  });

  it("offers a retry when the log cannot be read", async () => {
    const { routes } = show([], 0, { [AUDIT]: { status: 500 } });
    const alert = await screen.findByRole("alert");
    routes[AUDIT] = {
      data: { items: [aRecord()], page: 0, size: 50, total: 1 },
    };
    expect(alert).toBeVisible();
    await userEvent.click(
      within(document.body).getByText("accounts.actions.retry"),
    );
    expect(await screen.findByText("ben")).toBeVisible();
  });
});
