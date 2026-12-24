// @vitest-environment jsdom
import { cleanup, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import PeoplePage from "@editor/accounts/settings/PeoplePage";
import {
  anAccount,
  installBackend,
  problem,
  type Routes,
} from "@editor/accounts/testing/fakeBackend";
import { renderAs, sessionOf } from "@editor/accounts/testing/render";

const USERS = "GET /api/v1/accounts/users";
const admin = anAccount({ role: "ADMIN" });
const ben = anAccount({
  id: "id-ben",
  username: "ben",
  displayName: null,
  email: "ben@elsewhere.test",
});

function show(routes: Routes = {}, refresh = vi.fn(async () => {})) {
  const backend = installBackend({
    [USERS]: { data: [admin, ben] },
    ...routes,
  });
  renderAs(sessionOf(admin, { refresh }), <PeoplePage />);
  return backend;
}

const rowOf = async (name: string) =>
  (await screen.findByText(name)).closest("tr") as HTMLElement;

async function choose(name: string, item: string) {
  const row = await rowOf(name);
  await userEvent.click(
    within(row).getByRole("button", { name: "accounts.people.actionsFor" }),
  );
  return screen.findByRole("menuitem", { name: item });
}

afterEach(cleanup);

describe("PeoplePage", () => {
  it("lists people and narrows them by any name or address", async () => {
    show();
    expect(await screen.findByText("Ada Park")).toBeVisible();
    const search = screen.getByRole("searchbox", {
      name: "accounts.people.search",
    });
    await userEvent.type(search, "ELSEWHERE");
    expect(screen.queryByText("Ada Park")).toBeNull();
    expect(screen.getByText("ben")).toBeVisible();
    await userEvent.type(search, "zzz");
    expect(
      await screen.findByText("accounts.people.noMatchTitle"),
    ).toBeVisible();
  });

  it("tells disabled and locked accounts apart from active ones", async () => {
    show({
      [USERS]: {
        data: [
          admin,
          { ...ben, locked: true },
          { ...ben, id: "id-cy", username: "cy", enabled: false, locked: true },
        ],
      },
    });
    expect(await rowOf("Ada Park")).toHaveTextContent("accounts.people.active");
    expect(await rowOf("ben")).toHaveTextContent("accounts.people.locked");
    expect(await rowOf("cy")).toHaveTextContent("accounts.people.disabled");
  });

  it("adds a person who must replace their first password", async () => {
    const { made } = show({
      "POST /api/v1/accounts/users": { status: 201, data: ben },
    });
    await userEvent.click(screen.getByText("accounts.people.add"));
    const dialog = await screen.findByRole("dialog");
    const field = (label: string) =>
      within(dialog).getByLabelText(label, { exact: false });
    await userEvent.click(
      within(dialog).getByText("accounts.people.addSubmit"),
    );
    expect(field("accounts.fields.username")).toHaveAccessibleDescription(
      "accounts.fields.required",
    );
    expect(made("POST /api/v1/accounts/users")).toHaveLength(0);

    await userEvent.type(field("accounts.fields.username"), " ben ");
    await userEvent.type(
      field("accounts.people.firstPassword"),
      "correct horse battery",
    );
    await userEvent.click(
      within(dialog).getByText("accounts.people.addSubmit"),
    );
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(made("POST /api/v1/accounts/users")[0].body).toEqual({
      username: "ben",
      role: "MEMBER",
      password: "correct horse battery",
      mustChangePassword: true,
    });
  });

  it("keeps the form open when the username is taken", async () => {
    show({
      "POST /api/v1/accounts/users": problem(409, "username_taken"),
    });
    await userEvent.click(screen.getByText("accounts.people.add"));
    const dialog = await screen.findByRole("dialog");
    await userEvent.type(
      within(dialog).getByLabelText("accounts.fields.username", {
        exact: false,
      }),
      "ben",
    );
    await userEvent.type(
      within(dialog).getByLabelText("accounts.people.firstPassword", {
        exact: false,
      }),
      "correct horse battery",
    );
    await userEvent.click(
      within(dialog).getByText("accounts.people.addSubmit"),
    );
    expect(await within(dialog).findByRole("alert")).toHaveTextContent(
      "accounts.people.usernameTaken",
    );
  });

  it("edits details and role, and re-reads the session after a change to yourself", async () => {
    const refresh = vi.fn(async () => {});
    const { made } = show(
      { "PATCH /api/v1/accounts/users/id-ada": { data: admin } },
      refresh,
    );
    await userEvent.click(await choose("Ada Park", "accounts.people.edit"));
    const dialog = await screen.findByRole("dialog");
    const name = within(dialog).getByLabelText("accounts.fields.displayName");
    await userEvent.clear(name);
    await userEvent.type(name, "Ada P");
    await userEvent.click(within(dialog).getByText("accounts.actions.save"));
    await waitFor(() => expect(refresh).toHaveBeenCalledOnce());
    expect(made("PATCH /api/v1/accounts/users/id-ada")[0].body).toEqual({
      displayName: "Ada P",
      email: "ada@example.test",
      role: "ADMIN",
    });
  });

  it("disables somebody else but never yourself", async () => {
    const { made } = show({
      "PATCH /api/v1/accounts/users/id-ben": { data: ben },
    });
    expect(await choose("Ada Park", "accounts.people.disable")).toBeDisabled();
    await userEvent.keyboard("{Escape}");
    await userEvent.click(await choose("ben", "accounts.people.disable"));
    await waitFor(() =>
      expect(made("PATCH /api/v1/accounts/users/id-ben")[0]?.body).toEqual({
        enabled: false,
      }),
    );
  });

  it("sets a temporary password", async () => {
    const { made } = show({
      "POST /api/v1/accounts/users/id-ben/password": { status: 204 },
    });
    await userEvent.click(await choose("ben", "accounts.people.reset"));
    await userEvent.type(
      await screen.findByLabelText("accounts.people.temporaryPassword"),
      "correct horse battery{Enter}",
    );
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(made("POST /api/v1/accounts/users/id-ben/password")[0].body).toEqual(
      { password: "correct horse battery" },
    );
  });

  it("explains why the last administrator cannot be deleted", async () => {
    show({
      "DELETE /api/v1/accounts/users/id-ben": problem(409, "last_admin"),
    });
    await userEvent.click(await choose("ben", "accounts.actions.delete"));
    const dialog = await screen.findByRole("dialog");
    await userEvent.click(
      within(dialog).getByText("accounts.people.deleteConfirm"),
    );
    expect(await within(dialog).findByRole("alert")).toHaveTextContent(
      "accounts.people.lastAdmin",
    );
  });
});
