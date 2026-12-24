// @vitest-environment jsdom
import { expect, it, vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter, useLocation } from "react-router-dom";
import { QuickNavRailHost } from "@editor/components/shared/quickNav/QuickNavRailHost";
import type { QuickNavEntry } from "@editor/components/shared/quickNav/QuickNavRailBase";
import {
  QuickNavHostProvider,
  useRegisterQuickNavView,
  type QuickNavHostActions,
} from "@editor/contexts/QuickNavHostContext";

vi.mock("@editor/ui/Icon", () => ({ Icon: () => null }));
vi.mock("@editor/components/shared/quickNav/QuickNavRailContainer", () => ({
  QuickNavRailContainer: ({
    groups,
    onOpenAccount,
    onOpenAccountShortcut,
    resolveAccountMenu,
  }: {
    groups: QuickNavEntry[][];
    onOpenAccount: () => void;
    onOpenAccountShortcut: (to: string) => void;
    resolveAccountMenu: () => QuickNavHostActions["accountMenu"];
  }) => (
    <>
      {groups.flat().map((entry) => (
        <button
          key={entry.id}
          disabled={entry.disabled}
          onClick={entry.disabled ? undefined : entry.onClick}
        >
          {entry.label}
        </button>
      ))}
      <button onClick={onOpenAccount}>Open settings</button>
      <button onClick={() => onOpenAccountShortcut("/settings/about")}>
        Open account shortcut
      </button>
      <button onClick={() => resolveAccountMenu()?.signOut?.()}>
        Sign out
      </button>
    </>
  ),
}));

function Host({ actions }: { actions: QuickNavHostActions }) {
  useRegisterQuickNavView({}, actions);
  const { pathname } = useLocation();
  return <output aria-label="Current path">{pathname}</output>;
}

function setup(path: string, actions: QuickNavHostActions = {}) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <QuickNavHostProvider>
        <Host actions={actions} />
        <QuickNavRailHost />
      </QuickNavHostProvider>
    </MemoryRouter>,
  );
}

it.each(["/settings/people", "/compress-pdf"])(
  "guards account menu navigation from %s against unsaved changes",
  (path) => {
    let allowNavigation = false;
    const requestNavigation = vi.fn((go: () => void) => {
      if (allowNavigation) go();
    });
    setup(path, { requestNavigation });
    fireEvent.click(
      screen.getByRole("button", { name: "Open account shortcut" }),
    );
    expect(requestNavigation).toHaveBeenCalledOnce();
    expect(screen.getByLabelText("Current path")).toHaveTextContent(path);
    fireEvent.click(screen.getByRole("button", { name: "Open settings" }));
    expect(requestNavigation).toHaveBeenCalledTimes(2);
    expect(screen.getByLabelText("Current path")).toHaveTextContent(path);

    allowNavigation = true;
    fireEvent.click(
      screen.getByRole("button", { name: "Open account shortcut" }),
    );
    expect(screen.getByLabelText("Current path")).toHaveTextContent(
      "/settings/about",
    );
    fireEvent.click(screen.getByRole("button", { name: "Open settings" }));
    expect(screen.getByLabelText("Current path")).toHaveTextContent(
      /^\/settings$/,
    );
  },
);

it("guards account menu sign-out against unsaved changes", () => {
  let allowNavigation = false;
  const requestNavigation = vi.fn((go: () => void) => {
    if (allowNavigation) go();
  });
  const signOut = vi.fn();
  setup("/settings/people", {
    requestNavigation,
    accountMenu: { shortcuts: [], signOut },
  });
  fireEvent.click(screen.getByRole("button", { name: "Sign out" }));
  expect(requestNavigation).toHaveBeenCalledOnce();
  expect(signOut).not.toHaveBeenCalled();

  allowNavigation = true;
  fireEvent.click(screen.getByRole("button", { name: "Sign out" }));
  expect(signOut).toHaveBeenCalledOnce();
});
