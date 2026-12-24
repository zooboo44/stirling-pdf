// @vitest-environment jsdom
import { cleanup, fireEvent, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { SetupScreen } from "@editor/accounts/entry/SetupScreen";
import { SignInScreen } from "@editor/accounts/entry/SignInScreen";
import { rememberedReturnPath } from "@editor/accounts/session/returnPath";
import {
  aStatus,
  installBackend,
  problem,
} from "@editor/accounts/testing/fakeBackend";
import { renderAs, sessionOf } from "@editor/accounts/testing/render";

const nobody = sessionOf(null);

beforeEach(() => sessionStorage.clear());
afterEach(() => {
  cleanup();
  delete window.STIRLING_PDF_API_BASE_URL;
});

describe("SignInScreen", () => {
  const providers = [
    { id: "google", label: "Google" },
    { id: "our idp", label: "Our IdP" },
  ];

  it("links each provider under the server's context path", () => {
    window.STIRLING_PDF_API_BASE_URL = "/tools/pdf/";
    renderAs(nobody, <SignInScreen status={aStatus({ providers })} />);
    expect(
      screen.getAllByRole("link").map((link) => link.getAttribute("href")),
    ).toEqual([
      "/tools/pdf/oauth2/authorization/google",
      "/tools/pdf/oauth2/authorization/our%20idp",
    ]);
  });

  it("remembers the page before leaving for a provider", () => {
    renderAs(
      nobody,
      <SignInScreen status={aStatus({ providers })} />,
      "/merge?x=1#a",
    );
    const link = screen.getAllByRole("link")[0];
    link.addEventListener("click", (event) => event.preventDefault());
    fireEvent.click(link);
    expect(rememberedReturnPath()).toBe("/merge?x=1#a");
  });

  it("hides the password form where passwords are off", () => {
    renderAs(
      nobody,
      <SignInScreen status={aStatus({ passwordSignIn: false, providers })} />,
    );
    expect(screen.queryByLabelText("accounts.fields.password")).toBeNull();
    expect(screen.getAllByRole("link")).toHaveLength(2);
  });

  it("says so when there is no way to sign in at all", () => {
    renderAs(
      nobody,
      <SignInScreen status={aStatus({ passwordSignIn: false })} />,
    );
    expect(screen.getByRole("alert")).toHaveTextContent(
      "accounts.signIn.noMethods",
    );
  });

  it("reports a provider that sent the browser back with an error", () => {
    renderAs(nobody, <SignInScreen status={aStatus()} />, "/login?error");
    expect(screen.getByRole("alert")).toHaveTextContent(
      "accounts.signIn.providerFailed",
    );
  });

  it("can show the password, with a button that says what it does", async () => {
    renderAs(nobody, <SignInScreen status={aStatus()} />);
    const password = screen.getByLabelText("accounts.fields.password");
    expect(password).toHaveAttribute("type", "password");
    await userEvent.click(
      screen.getByRole("button", { name: "accounts.password.show" }),
    );
    expect(password).toHaveAttribute("type", "text");
    expect(
      screen.getByRole("button", { name: "accounts.password.hide" }),
    ).toBeVisible();
  });
});

describe("SetupScreen", () => {
  async function fill(password: string, repeat = password) {
    await userEvent.type(screen.getByLabelText("accounts.setup.code"), "CODE");
    await userEvent.type(
      screen.getByLabelText("accounts.fields.username"),
      "ada",
    );
    await userEvent.type(
      screen.getByLabelText("accounts.fields.password"),
      password,
    );
    await userEvent.type(
      screen.getByLabelText("accounts.fields.repeatPassword"),
      `${repeat}{Enter}`,
    );
  }

  it("checks the form before asking the server", async () => {
    const { calls } = installBackend({});
    renderAs(nobody, <SetupScreen onAlreadyDone={vi.fn()} />);
    await fill("short", "different");
    const password = screen.getByLabelText("accounts.fields.password");
    expect(password).toHaveAttribute("aria-invalid", "true");
    expect(password).toHaveAccessibleDescription("accounts.password.tooShort");
    expect(
      screen.getByLabelText("accounts.fields.repeatPassword"),
    ).toHaveAccessibleDescription("accounts.password.mismatch");
    expect(calls).toHaveLength(0);
  });

  it("explains a wrong code", async () => {
    installBackend({
      "POST /api/v1/accounts/setup": problem(403, "setup_code_wrong"),
    });
    const signIn = vi.fn();
    renderAs(
      sessionOf(null, { signIn }),
      <SetupScreen onAlreadyDone={vi.fn()} />,
    );
    await fill("correct horse battery");
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "accounts.setup.wrongCode",
    );
    expect(signIn).not.toHaveBeenCalled();
  });

  it("steps aside when somebody else finished setup first", async () => {
    installBackend({
      "POST /api/v1/accounts/setup": problem(409, "setup_closed"),
    });
    const onAlreadyDone = vi.fn();
    renderAs(nobody, <SetupScreen onAlreadyDone={onAlreadyDone} />);
    await fill("correct horse battery");
    await waitFor(() => expect(onAlreadyDone).toHaveBeenCalledOnce());
  });
});
