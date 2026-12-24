// @vitest-environment jsdom
import { StrictMode, useEffect } from "react";
import { act, cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MantineProvider } from "@mantine/core";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter, useLocation } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AccountGate } from "@editor/accounts/entry/AccountGate";
import { AccountSessionProvider } from "@editor/accounts/session/AccountSessionProvider";
import { rememberReturnPath } from "@editor/accounts/session/returnPath";
import {
  aStatus,
  anAccount,
  installBackend,
  problem,
  type Routes,
} from "@editor/accounts/testing/fakeBackend";
import { useAuth } from "@editor/auth/UseSession";
import { AppConfigProvider } from "@editor/contexts/AppConfigContext";
import apiClient from "@editor/services/apiClient";
import { expectConsole } from "@editor/tests/failOnConsole";

const CONFIG = "GET /api/v1/config/app-config";
const ME = "GET /api/v1/accounts/me";
const STATUS = "GET /api/v1/accounts/status";
const SIGN_IN = "POST /api/v1/accounts/session";
const NOBODY = problem(401, "sign_in_required");

const mounts = vi.fn();

function App() {
  const { pathname, search, hash } = useLocation();
  const { displayName, isAdmin, signOut } = useAuth();
  useEffect(() => void mounts(), []);
  return (
    <div>
      <p>the app</p>
      <output data-testid="url">{`${pathname}${search}${hash}`}</output>
      <output data-testid="who">{`${displayName} ${isAdmin}`}</output>
      <button onClick={() => void signOut()}>leave</button>
    </div>
  );
}

function open(path: string, routes: Routes) {
  // AppConfigContext and the base path read the real address, not the router's.
  window.history.replaceState(null, "", path);
  const backend = installBackend(routes);
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  render(
    <StrictMode>
      <QueryClientProvider client={client}>
        <MantineProvider env="test">
          <MemoryRouter initialEntries={[path]}>
            <AppConfigProvider>
              <AccountSessionProvider>
                <AccountGate>
                  <App />
                </AccountGate>
              </AccountSessionProvider>
            </AppConfigProvider>
          </MemoryRouter>
        </MantineProvider>
      </QueryClientProvider>
    </StrictMode>,
  );
  return backend;
}

/** A server with sign-in on whose /me answers once the right password was given. */
function signInServer(account = anAccount(), changes: Routes = {}): Routes {
  let signedIn = false;
  return {
    [CONFIG]: { data: { enableLogin: true } },
    [STATUS]: { data: aStatus() },
    [ME]: () => (signedIn ? { data: account } : NOBODY),
    [SIGN_IN]: ({ body }) => {
      if ((body as { password: string }).password !== "correct horse") {
        return problem(401, "sign_in_failed");
      }
      signedIn = true;
      return { data: account };
    },
    "DELETE /api/v1/accounts/session": () => {
      signedIn = false;
      return { status: 204 };
    },
    ...changes,
  };
}

const url = () => screen.getByTestId("url").textContent;

async function signIn(password = "correct horse") {
  await userEvent.type(
    await screen.findByLabelText("accounts.fields.username"),
    "ada",
  );
  await userEvent.type(
    screen.getByLabelText("accounts.fields.password"),
    `${password}{Enter}`,
  );
}

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  mounts.mockClear();
});
afterEach(cleanup);

describe("with sign-in off", () => {
  it("shows the app at once and never asks about accounts", async () => {
    const { calls } = open("/merge", {
      [CONFIG]: { data: { enableLogin: false } },
    });
    expect(screen.getByText("the app")).toBeVisible();
    const before = mounts.mock.calls.length;
    await waitFor(() => expect(calls.length).toBeGreaterThan(0));
    await act(async () => {});
    expect(screen.getByTestId("who")).toHaveTextContent("null undefined");
    expect(mounts).toHaveBeenCalledTimes(before);
    expect(calls.every((call) => call.url.endsWith("/app-config"))).toBe(true);
  });

  it("opens the app on /login too, after asking the server", async () => {
    const { calls } = open("/login", {
      [CONFIG]: { data: { enableLogin: false } },
    });
    expect(await screen.findByText("the app")).toBeVisible();
    expect(calls.some((call) => call.url.includes("/accounts/"))).toBe(false);
  });

  it("leaves the app usable when the server cannot be reached", async () => {
    expectConsole.error(/Failed to fetch app config/);
    open("/merge", { [CONFIG]: { status: 503 } });
    await act(async () => {});
    expect(await screen.findByText("the app")).toBeVisible();
  });
});

describe("with sign-in on", () => {
  it("asks for a password and then opens the page that was asked for", async () => {
    open("/merge?x=1#top", signInServer(anAccount({ role: "ADMIN" })));
    await signIn();
    expect(await screen.findByText("the app")).toBeVisible();
    expect(url()).toBe("/merge?x=1#top");
    expect(screen.getByTestId("who")).toHaveTextContent("Ada Park true");
  });

  it("treats a 401 from the config itself as sign-in being on", async () => {
    open("/merge", {
      [CONFIG]: NOBODY,
      [ME]: NOBODY,
      [STATUS]: { data: aStatus() },
    });
    expect(await screen.findByText("accounts.signIn.title")).toBeVisible();
  });

  it("explains a rejected password and clears it", async () => {
    open("/", signInServer());
    await signIn("wrong");
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "accounts.signIn.rejected",
    );
    const password = screen.getByLabelText("accounts.fields.password");
    expect(password).toHaveValue("");
    expect(password).toHaveFocus();
    expect(screen.getByLabelText("accounts.fields.username")).toHaveValue(
      "ada",
    );
  });

  it("returns to sign-in over the same page when the session ends", async () => {
    const { routes } = open("/settings/people", signInServer());
    await signIn();
    await screen.findByText("the app");
    routes["GET /api/v1/files"] = NOBODY;
    routes[ME] = NOBODY;
    await act(async () => {
      await apiClient.get("/api/v1/files").catch(() => {});
    });
    expect(await screen.findByText("accounts.signIn.expired")).toBeVisible();
    expect(screen.queryByText("the app")).not.toBeInTheDocument();

    routes[ME] = { data: anAccount() };
    await signIn();
    await screen.findByText("the app");
    expect(url()).toBe("/settings/people");
  });

  it("keeps the app open when one request is refused but the session is fine", async () => {
    const { routes, made } = open("/merge", signInServer());
    await signIn();
    await screen.findByText("the app");
    const before = made(ME).length;
    routes["GET /api/v1/odd"] = { status: 401 };
    await act(async () => {
      await apiClient.get("/api/v1/odd").catch(() => {});
    });
    await waitFor(() => expect(made(ME).length).toBe(before + 1));
    expect(screen.getByText("the app")).toBeVisible();
  });

  it("does not tell a first visitor that a session ended", async () => {
    let answer = () => {};
    const held = new Promise<void>((resolve) => (answer = resolve));
    const { made } = open(
      "/merge",
      signInServer(anAccount(), {
        [ME]: () => held.then(() => NOBODY),
        "GET /api/v1/files": NOBODY,
      }),
    );
    await waitFor(() => expect(made(ME).length).toBeGreaterThan(0));
    await act(async () => {
      await apiClient.get("/api/v1/files").catch(() => {});
      answer();
    });
    expect(await screen.findByText("accounts.signIn.title")).toBeVisible();
    await act(async () => {});
    expect(screen.queryByText("accounts.signIn.expired")).toBeNull();
  });

  it("does not call a deliberate sign-out an expired session", async () => {
    open("/merge", signInServer());
    await signIn();
    await userEvent.click(await screen.findByText("leave"));
    expect(await screen.findByText("accounts.signIn.title")).toBeVisible();
    expect(screen.queryByText("accounts.signIn.expired")).toBeNull();
  });

  it("offers a retry when the session cannot be looked up", async () => {
    const { routes } = open(
      "/merge",
      signInServer(anAccount(), { [ME]: { status: 500 } }),
    );
    await screen.findByText("accounts.entry.problem");
    routes[ME] = { data: anAccount() };
    await userEvent.click(screen.getByText("accounts.actions.retry"));
    expect(await screen.findByText("the app")).toBeVisible();
  });

  it("holds the start screen back once a browser knows sign-in is on", async () => {
    localStorage.setItem("accounts.signInRequired", "true");
    open("/", signInServer());
    expect(screen.queryByText("the app")).not.toBeInTheDocument();
    expect(mounts).not.toHaveBeenCalled();
    expect(await screen.findByText("accounts.signIn.title")).toBeVisible();
  });
});

describe("where signing in leads", () => {
  it.each([
    ["/login?from=%2Fsettings%2Fspaces", "/settings/spaces"],
    ["/login", "/"],
    ["/login?from=https%3A%2F%2Fevil.test%2F", "/"],
    ["/login?from=%2F%2Fevil.test", "/"],
    ["/login?from=%2F%09%2Fevil.test", "/"],
  ])("%s opens %s", async (from, expected) => {
    open(from, signInServer());
    await signIn();
    await screen.findByText("the app");
    expect(url()).toBe(expected);
  });

  it("comes back from a provider to the page that was open before", async () => {
    rememberReturnPath("/merge?x=1");
    open("/", {
      [CONFIG]: { data: { enableLogin: true } },
      [ME]: { data: anAccount() },
    });
    await waitFor(() => expect(url()).toBe("/merge?x=1"));
    expect(sessionStorage.getItem("accounts.returnPath")).toBeNull();
  });

  it("ignores a remembered page when another one was opened directly", async () => {
    rememberReturnPath("/merge");
    open("/split", {
      [CONFIG]: { data: { enableLogin: true } },
      [ME]: { data: anAccount() },
    });
    await screen.findByText("the app");
    await waitFor(() =>
      expect(sessionStorage.getItem("accounts.returnPath")).toBeNull(),
    );
    expect(url()).toBe("/split");
  });
});

describe("a password set by somebody else", () => {
  it("has to be replaced before the app opens", async () => {
    let account = anAccount({ mustChangePassword: true });
    const { made } = open("/merge", {
      [CONFIG]: { data: { enableLogin: true } },
      [ME]: () => ({ data: account }),
      "POST /api/v1/accounts/me/password": () => {
        account = anAccount();
        return { status: 204 };
      },
    });
    await screen.findByText("accounts.newPassword.title");
    expect(screen.queryByTestId("url")).not.toBeInTheDocument();
    await userEvent.type(
      screen.getByLabelText("accounts.password.current"),
      "temporary one",
    );
    await userEvent.type(
      screen.getByLabelText("accounts.password.next"),
      "correct horse battery",
    );
    await userEvent.type(
      screen.getByLabelText("accounts.password.repeatNext"),
      "correct horse battery",
    );
    await userEvent.click(screen.getByText("accounts.newPassword.submit"));
    expect(await screen.findByTestId("url")).toHaveTextContent("/merge");
    expect(made("POST /api/v1/accounts/me/password")[0].body).toEqual({
      currentPassword: "temporary one",
      newPassword: "correct horse battery",
    });
  });
});

describe("a server without accounts", () => {
  it("shows setup, then opens the app as the new administrator", async () => {
    const admin = anAccount({ role: "ADMIN" });
    const { made } = open(
      "/",
      signInServer(admin, {
        [STATUS]: { data: aStatus({ setupRequired: true }) },
        "POST /api/v1/accounts/setup": { status: 201, data: admin },
      }),
    );
    await userEvent.type(
      await screen.findByLabelText("accounts.setup.code"),
      " ABC-123 ",
    );
    await userEvent.type(
      screen.getByLabelText("accounts.fields.username"),
      "ada",
    );
    await userEvent.type(
      screen.getByLabelText("accounts.fields.password"),
      "correct horse",
    );
    await userEvent.type(
      screen.getByLabelText("accounts.fields.repeatPassword"),
      "correct horse{Enter}",
    );
    expect(await screen.findByTestId("who")).toHaveTextContent("true");
    expect(made("POST /api/v1/accounts/setup")[0].body).toEqual({
      code: "ABC-123",
      username: "ada",
      password: "correct horse",
    });
  });
});
