// @vitest-environment jsdom
import { cleanup, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiKeysPanel } from "@editor/accounts/settings/ApiKeysPanel";
import MyAccountPage from "@editor/accounts/settings/MyAccountPage";
import {
  anAccount,
  installBackend,
  problem,
} from "@editor/accounts/testing/fakeBackend";
import { renderAs, sessionOf } from "@editor/accounts/testing/render";

const KEYS = "GET /api/v1/accounts/me/keys";
const KEY = {
  id: "k1",
  label: "Scanner",
  prefix: "ab12",
  createdAt: "2026-01-01T00:00:00Z",
  lastUsedAt: null,
  expiresAt: null,
};

afterEach(cleanup);

describe("MyAccountPage", () => {
  it("saves the profile and reads it back", async () => {
    const { made } = installBackend({
      [KEYS]: { data: [] },
      "PATCH /api/v1/accounts/me": { data: anAccount() },
    });
    const refresh = vi.fn(async () => {});
    renderAs(sessionOf(anAccount(), { refresh }), <MyAccountPage />);
    const save = screen.getByRole("button", {
      name: "accounts.mine.saveProfile",
    });
    expect(save).toBeDisabled();
    await userEvent.clear(screen.getByLabelText("accounts.fields.displayName"));
    await userEvent.click(save);
    await waitFor(() => expect(refresh).toHaveBeenCalledOnce());
    // An empty name is sent, since that is how it is cleared.
    expect(made("PATCH /api/v1/accounts/me")[0].body).toEqual({
      displayName: "",
      email: "ada@example.test",
    });
  });

  it("explains a wrong current password", async () => {
    installBackend({
      [KEYS]: { data: [] },
      "POST /api/v1/accounts/me/password": problem(
        400,
        "current_password_wrong",
      ),
    });
    renderAs(sessionOf(anAccount()), <MyAccountPage />);
    await userEvent.type(
      screen.getByLabelText("accounts.password.current"),
      "not it",
    );
    await userEvent.type(
      screen.getByLabelText("accounts.password.next"),
      "correct horse battery",
    );
    await userEvent.type(
      screen.getByLabelText("accounts.password.repeatNext"),
      "correct horse battery{Enter}",
    );
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "accounts.password.wrongCurrent",
    );
  });

  it("offers no password form to an account without one", () => {
    installBackend({ [KEYS]: { data: [] } });
    renderAs(sessionOf(anAccount({ hasPassword: false })), <MyAccountPage />);
    expect(screen.getByText("accounts.mine.noPassword")).toBeVisible();
    expect(screen.queryByLabelText("accounts.password.current")).toBeNull();
  });
});

describe("ApiKeysPanel", () => {
  const show = () => renderAs(sessionOf(anAccount()), <ApiKeysPanel />);

  it("says when there are none", async () => {
    installBackend({ [KEYS]: { data: [] } });
    show();
    expect(await screen.findByText("accounts.keys.emptyTitle")).toBeVisible();
  });

  it("offers a retry when the list fails", async () => {
    const { routes } = installBackend({ [KEYS]: { status: 500 } });
    show();
    await screen.findByRole("alert");
    routes[KEYS] = { data: [KEY] };
    await userEvent.click(screen.getByText("accounts.actions.retry"));
    expect(await screen.findByText("Scanner")).toBeVisible();
  });

  it("shows a new key once and nowhere afterwards", async () => {
    const { routes, made } = installBackend({
      [KEYS]: { data: [] },
      "POST /api/v1/accounts/me/keys": () => {
        routes[KEYS] = { data: [KEY] };
        return { status: 201, data: { ...KEY, key: "ab12.the-secret" } };
      },
    });
    show();
    await userEvent.click(
      screen.getByRole("button", { name: "accounts.keys.create" }),
    );
    await userEvent.type(
      await screen.findByLabelText("accounts.keys.name"),
      "Scanner",
    );
    await userEvent.click(screen.getByText("accounts.keys.createSubmit"));
    expect(await screen.findByText("ab12.the-secret")).toBeVisible();
    await userEvent.keyboard("{Escape}");
    expect(screen.getByText("ab12.the-secret")).toBeVisible();

    await userEvent.click(screen.getByText("accounts.keys.revealDone"));
    await waitFor(() =>
      expect(document.body).not.toHaveTextContent("the-secret"),
    );
    expect(await screen.findByText("Scanner")).toBeVisible();

    const sent = made("POST /api/v1/accounts/me/keys")[0].body as {
      label: string;
      expiresAt: string;
    };
    expect(sent.label).toBe("Scanner");
    const days = (Date.parse(sent.expiresAt) - Date.now()) / 86_400_000;
    expect(days).toBeCloseTo(90, 1);
  });

  it("revokes only after asking", async () => {
    const { routes, made } = installBackend({
      [KEYS]: { data: [KEY] },
      "DELETE /api/v1/accounts/me/keys/k1": () => {
        routes[KEYS] = { data: [] };
        return { status: 204 };
      },
    });
    show();
    await userEvent.click(await screen.findByText("accounts.keys.revoke"));
    const dialog = await screen.findByRole("dialog");
    expect(made("DELETE /api/v1/accounts/me/keys/k1")).toHaveLength(0);
    await userEvent.click(within(dialog).getByText("accounts.keys.revoke"));
    expect(await screen.findByText("accounts.keys.emptyTitle")).toBeVisible();
  });
});
