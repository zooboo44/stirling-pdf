// @vitest-environment jsdom
import { fireEvent, render, screen } from "@testing-library/react";
import { expect, it, vi } from "vitest";
import { SignMenu } from "@editor/components/shared/signing/SignMenu";
import type { QuickNavToolReasons } from "@editor/contexts/QuickNavHostContext";
import type { ToolId } from "@editor/types/toolId";

vi.mock("react-i18next", () => ({
  useTranslation: () => ({
    t: (key: string, fallback?: string) => fallback ?? key,
  }),
}));

function setup(reasons: QuickNavToolReasons = {}, hidden?: ToolId[]) {
  const onSelect = vi.fn();
  const onClose = vi.fn();
  render(
    <SignMenu
      opened
      onClose={onClose}
      onSelect={onSelect}
      reasons={reasons}
      hidden={hidden}
    >
      <button>Sign</button>
    </SignMenu>,
  );
  return { onSelect, onClose };
}

it.each([
  [/Personal signature/, "sign"],
  [/Digital signature/, "certSign"],
])("opens the tool behind %s and closes", (name, tool) => {
  const { onSelect, onClose } = setup();
  expect(screen.getByRole("dialog", { name: "Sign" })).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name }));
  expect(onSelect).toHaveBeenCalledWith(tool);
  expect(onClose).toHaveBeenCalledTimes(1);
});

it("disables a tool the server cannot run and says why", () => {
  setup({ certSign: "Disabled by server administrator" });
  expect(
    screen.getByRole("button", { name: /Digital signature/ }),
  ).toBeDisabled();
  expect(
    screen.getByText("Disabled by server administrator"),
  ).toBeInTheDocument();
});

it("returns focus to the trigger on Escape", () => {
  const { onClose } = setup();
  const tool = screen.getByRole("button", { name: /Personal signature/ });
  tool.focus();
  fireEvent.keyDown(tool, { key: "Escape" });
  expect(onClose).toHaveBeenCalledTimes(1);
  expect(screen.getByRole("button", { name: "Sign" })).toHaveFocus();
});

it("leaves out the signing options the hide-unavailable-tools setting hides", () => {
  setup({}, ["certSign"]);
  expect(
    screen.getByRole("button", { name: /Personal signature/ }),
  ).toBeInTheDocument();
  expect(
    screen.queryByRole("button", { name: /Digital signature/ }),
  ).toBeNull();
});
