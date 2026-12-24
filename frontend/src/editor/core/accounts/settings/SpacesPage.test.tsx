// @vitest-environment jsdom
import { cleanup, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { Account, Space, SpaceRole } from "@editor/accounts/api/types";
import SpacesPage from "@editor/accounts/settings/SpacesPage";
import {
  anAccount,
  installBackend,
  problem,
  type Routes,
} from "@editor/accounts/testing/fakeBackend";
import { renderAs, sessionOf } from "@editor/accounts/testing/render";
import { downloadBlob } from "@editor/utils/downloadUtils";

vi.mock("@editor/utils/downloadUtils", () => ({ downloadBlob: vi.fn() }));

const SPACES = "GET /api/v1/spaces";
const FILES = "GET /api/v1/spaces/s1/files";
const PLAN = {
  id: "f1",
  name: "plan.pdf",
  size: 2048,
  uploadedBy: "ben",
  uploadedAt: "2026-02-01T00:00:00Z",
};

function aSpace(role: SpaceRole): Space {
  return {
    id: "s1",
    name: "Garden",
    role,
    createdAt: "2026-01-01T00:00:00Z",
    members: [
      { accountId: "id-ada", username: "ada", displayName: "Ada Park", role },
      {
        accountId: "id-ben",
        username: "ben",
        displayName: null,
        role: "VIEWER",
      },
    ],
  };
}

async function openSpace(
  role: SpaceRole,
  routes: Routes = {},
  account: Account = anAccount(),
) {
  const backend = installBackend({
    [SPACES]: { data: [aSpace(role)] },
    [FILES]: { data: [PLAN] },
    ...routes,
  });
  renderAs(sessionOf(account), <SpacesPage />);
  await userEvent.click(await screen.findByText("Garden"));
  await screen.findByText("plan.pdf");
  return backend;
}

const button = (name: string) => screen.getByRole("button", { name });

beforeEach(() => vi.mocked(downloadBlob).mockClear());
afterEach(cleanup);

describe("the list of spaces", () => {
  it("lets you type the name as soon as the form opens", async () => {
    installBackend({ [SPACES]: { data: [] } });
    renderAs(sessionOf(anAccount()), <SpacesPage />);
    await userEvent.click(
      await screen.findByRole("button", { name: "accounts.spaces.create" }),
    );
    const name = await screen.findByLabelText("accounts.spaces.name");
    await waitFor(() => expect(document.activeElement).toBe(name));
  });

  it("creates the first one", async () => {
    const { routes, made } = installBackend({
      [SPACES]: { data: [] },
      "POST /api/v1/spaces": () => {
        routes[SPACES] = { data: [aSpace("OWNER")] };
        return { status: 201, data: aSpace("OWNER") };
      },
    });
    renderAs(sessionOf(anAccount()), <SpacesPage />);
    await screen.findByText("accounts.spaces.emptyTitle");
    await userEvent.click(button("accounts.spaces.create"));
    await userEvent.type(
      await screen.findByLabelText("accounts.spaces.name"),
      " Garden {Enter}",
    );
    expect(await screen.findByText("Garden")).toBeVisible();
    expect(made("POST /api/v1/spaces")[0].body).toEqual({ name: "Garden" });
  });

  it("offers a retry when it cannot be read", async () => {
    const { routes } = installBackend({ [SPACES]: { status: 500 } });
    renderAs(sessionOf(anAccount()), <SpacesPage />);
    await screen.findByRole("alert");
    routes[SPACES] = { data: [aSpace("VIEWER")] };
    await userEvent.click(screen.getByText("accounts.actions.retry"));
    expect(await screen.findByText("Garden")).toBeVisible();
  });
});

describe("what each role may do", () => {
  it.each([
    ["VIEWER", false, false],
    ["EDITOR", true, false],
    ["OWNER", true, true],
  ] as const)("%s", async (role, edits, manages) => {
    await openSpace(role);
    const has = (name: string) =>
      screen.queryAllByRole("button", { name }).length > 0;
    expect(has("accounts.spaces.download")).toBe(true);
    expect(has("accounts.spaces.upload")).toBe(edits);
    expect(has("accounts.actions.delete")).toBe(edits);
    expect(has("accounts.spaces.rename")).toBe(manages);
    expect(has("accounts.spaces.addMember")).toBe(manages);
    expect(has("accounts.spaces.removeMember")).toBe(manages);
  });
});

describe("an owner", () => {
  it("renames the space", async () => {
    const { made } = await openSpace("OWNER", {
      "PATCH /api/v1/spaces/s1": { data: aSpace("OWNER") },
    });
    await userEvent.click(button("accounts.spaces.rename"));
    const name = await screen.findByLabelText("accounts.spaces.name");
    await userEvent.clear(name);
    await userEvent.type(name, "Orchard{Enter}");
    await waitFor(() =>
      expect(made("PATCH /api/v1/spaces/s1")[0]?.body).toEqual({
        name: "Orchard",
      }),
    );
  });

  it("can back out of deleting it, and returns to the list after", async () => {
    const { routes, made } = await openSpace("OWNER", {
      "DELETE /api/v1/spaces/s1": () => {
        routes[SPACES] = { data: [] };
        return { status: 204 };
      },
    });
    const ask = async () => {
      await userEvent.click(
        screen.getAllByRole("button", { name: "accounts.actions.delete" })[0],
      );
      return within(await screen.findByRole("dialog"));
    };
    await userEvent.click((await ask()).getByText("accounts.actions.cancel"));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(screen.getByText("plan.pdf")).toBeVisible();
    expect(made("DELETE /api/v1/spaces/s1")).toHaveLength(0);

    await userEvent.click(
      (await ask()).getByText("accounts.spaces.deleteConfirm"),
    );
    expect(await screen.findByText("accounts.spaces.emptyTitle")).toBeVisible();
  });

  it("is told that a space needs an owner", async () => {
    await openSpace("OWNER", {
      "DELETE /api/v1/spaces/s1/members/id-ada": { status: 409 },
    });
    const row = screen.getByText("Ada Park").closest("tr") as HTMLElement;
    await userEvent.click(
      within(row).getByText("accounts.spaces.removeMember"),
    );
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "accounts.spaces.lastOwner",
    );
  });

  it("adds a member by username, since only administrators see the list", async () => {
    const { made, calls } = await openSpace("OWNER", {
      "POST /api/v1/spaces/s1/members": { status: 201 },
    });
    await userEvent.click(button("accounts.spaces.addMember"));
    await userEvent.type(
      await screen.findByLabelText("accounts.fields.username"),
      " cy ",
    );
    await userEvent.click(screen.getByText("accounts.people.addSubmit"));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(made("POST /api/v1/spaces/s1/members")[0].body).toEqual({
      username: "cy",
      role: "VIEWER",
    });
    expect(calls.some((call) => call.url.endsWith("/users"))).toBe(false);
  });

  it.each([
    [404, "account_unknown", "accounts.spaces.unknownAccount"],
    [409, "already_member", "accounts.spaces.alreadyMember"],
  ])("is told why nobody was added: %s %s", async (status, code, message) => {
    await openSpace("OWNER", {
      "POST /api/v1/spaces/s1/members": problem(status, code),
    });
    await userEvent.click(button("accounts.spaces.addMember"));
    await userEvent.type(
      await screen.findByLabelText("accounts.fields.username"),
      "cy",
    );
    await userEvent.click(screen.getByText("accounts.people.addSubmit"));
    const dialog = within(await screen.findByRole("dialog"));
    expect(await dialog.findByRole("alert")).toHaveTextContent(message);
  });

  it("who is an administrator picks from people not yet in the space", async () => {
    await openSpace(
      "OWNER",
      {
        "GET /api/v1/accounts/users": {
          data: [
            anAccount(),
            anAccount({ id: "id-cy", username: "cy", displayName: null }),
            anAccount({
              id: "id-dee",
              username: "dee",
              displayName: null,
              enabled: false,
            }),
          ],
        },
      },
      anAccount({ role: "ADMIN" }),
    );
    await userEvent.click(button("accounts.spaces.addMember"));
    await userEvent.click(
      await screen.findByRole("textbox", { name: "accounts.people.person" }),
    );
    expect(await screen.findByRole("option", { name: "cy" })).toBeVisible();
    expect(screen.queryByRole("option", { name: /ada/ })).toBeNull();
    expect(screen.queryByRole("option", { name: "dee" })).toBeNull();
  });
});

describe("files", () => {
  const picker = () =>
    document.querySelector<HTMLInputElement>('input[type="file"]')!;

  it("are uploaded one by one and listed", async () => {
    const { routes, made } = await openSpace("EDITOR", {
      "POST /api/v1/spaces/s1/files": () => {
        routes[FILES] = { data: [PLAN, { ...PLAN, id: "f2", name: "b.pdf" }] };
        return { status: 201 };
      },
    });
    await userEvent.upload(picker(), [
      new File(["a"], "a.pdf"),
      new File(["b"], "b.pdf"),
    ]);
    expect(await screen.findByText("b.pdf")).toBeVisible();
    expect(made("POST /api/v1/spaces/s1/files")).toHaveLength(2);
  });

  it("that are too large are explained", async () => {
    await openSpace("EDITOR", {
      "POST /api/v1/spaces/s1/files": { status: 413 },
    });
    await userEvent.upload(picker(), new File(["a"], "a.pdf"));
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "accounts.spaces.tooLarge",
    );
  });

  it("are downloaded under their own name", async () => {
    const blob = new Blob(["%PDF"]);
    await openSpace("VIEWER", {
      "GET /api/v1/spaces/s1/files/f1": { data: blob },
    });
    await userEvent.click(button("accounts.spaces.download"));
    await waitFor(() =>
      expect(downloadBlob).toHaveBeenCalledWith(blob, "plan.pdf"),
    );
  });

  it("are deleted only after asking", async () => {
    const { routes, made } = await openSpace("EDITOR", {
      "DELETE /api/v1/spaces/s1/files/f1": () => {
        routes[FILES] = { data: [] };
        return { status: 204 };
      },
    });
    await userEvent.click(button("accounts.actions.delete"));
    const dialog = await screen.findByRole("dialog");
    expect(made("DELETE /api/v1/spaces/s1/files/f1")).toHaveLength(0);
    await userEvent.click(
      within(dialog).getByText("accounts.spaces.deleteFileConfirm"),
    );
    expect(
      await screen.findByText("accounts.spaces.noFilesTitle"),
    ).toBeVisible();
  });
});
