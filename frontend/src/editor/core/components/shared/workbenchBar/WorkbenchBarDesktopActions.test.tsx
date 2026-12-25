// @vitest-environment jsdom
import { describe, expect, test, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import { MantineProvider } from "@mantine/core";
import WorkbenchBarDesktopActions from "@editor/components/shared/workbenchBar/WorkbenchBarDesktopActions";

const renderActions = (actionsDisabled = false) =>
  render(
    <MantineProvider>
      <WorkbenchBarDesktopActions
        currentView="viewer"
        showsFileActions
        actionsDisabled={actionsDisabled}
        policyEnforcing={false}
        downloadLabel="Download"
        downloadIconName="download"
        onPrint={vi.fn()}
        onExport={vi.fn()}
        onClose={vi.fn()}
      />
    </MantineProvider>,
  );

describe("WorkbenchBarDesktopActions", () => {
  test("disables saving and printing while file actions are off", () => {
    renderActions(true);
    expect(screen.getByRole("button", { name: "Download" })).toBeDisabled();
    expect(screen.getByRole("button", { name: /print/i })).toBeDisabled();
  });

  test("keeps saving available otherwise", () => {
    renderActions();
    expect(screen.getByRole("button", { name: "Download" })).toBeEnabled();
  });
});
