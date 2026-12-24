// @vitest-environment jsdom
import { beforeEach, describe, expect, test, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MantineProvider } from "@mantine/core";
import AddFileCard from "@editor/components/fileEditor/AddFileCard";

const mocks = vi.hoisted(() => ({
  openFilesModal: vi.fn(),
  openFilesFromDisk: vi.fn(),
  config: { enableMobileScanner: true } as { enableMobileScanner: boolean },
}));

vi.mock("react-i18next", () => ({
  initReactI18next: { type: "3rdParty", init: vi.fn() },
  useTranslation: () => ({
    t: (key: string, fallback?: string) => fallback ?? key,
  }),
}));
vi.mock("@editor/contexts/FilesModalContext", () => ({
  useFilesModalContext: () => ({ openFilesModal: mocks.openFilesModal }),
}));
vi.mock("@editor/contexts/AppConfigContext", () => ({
  useAppConfig: () => ({ config: mocks.config }),
}));
vi.mock("@editor/hooks/useIsMobile", () => ({ useIsPhone: () => false }));
vi.mock("@editor/services/openFilesFromDisk", () => ({
  openFilesFromDisk: mocks.openFilesFromDisk,
}));
vi.mock("@editor/components/shared/MobileUploadModal", () => ({
  default: ({ opened }: { opened: boolean }) =>
    opened ? <div>mobile upload modal</div> : null,
}));
vi.mock("@editor/ui/Logo", () => ({ Logo: () => null }));

function renderCard(onFilesSelected = vi.fn()) {
  render(
    // Test env drops Mantine's transitions and portals, so the menu opens
    // synchronously instead of racing the timeout under a loaded CI run.
    <MantineProvider env="test">
      <AddFileCard onFilesSelected={onFilesSelected} />
    </MantineProvider>,
  );
  return onFilesSelected;
}

async function openMoreOptions() {
  await userEvent.click(
    screen.getByRole("button", { name: "More upload options" }),
  );
}

describe("AddFileCard", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.config = { enableMobileScanner: true };
  });

  test("Add Files opens the file library", async () => {
    renderCard();
    await userEvent.click(screen.getByRole("button", { name: "Add Files" }));
    expect(mocks.openFilesModal).toHaveBeenCalledTimes(1);
    expect(mocks.openFilesFromDisk).not.toHaveBeenCalled();
  });

  test("the computer upload hands picked files to the workbench", async () => {
    const picked = [new File(["%PDF"], "a.pdf")];
    mocks.openFilesFromDisk.mockResolvedValue(picked);
    const onFilesSelected = renderCard();

    await openMoreOptions();
    await userEvent.click(
      await screen.findByRole("menuitem", { name: "Upload from computer" }),
    );

    await waitFor(() => expect(onFilesSelected).toHaveBeenCalledWith(picked));
    expect(mocks.openFilesModal).not.toHaveBeenCalled();
  });

  test("the menu trigger carries the menu's state", async () => {
    renderCard();
    await openMoreOptions();
    expect(
      screen
        .getByRole("button", { name: "More upload options" })
        .getAttribute("aria-expanded"),
    ).toBe("true");
  });

  test("the mobile upload opens the mobile upload modal", async () => {
    renderCard();
    await openMoreOptions();
    await userEvent.click(
      await screen.findByRole("menuitem", { name: "Upload from Mobile" }),
    );
    expect(screen.getByText("mobile upload modal")).toBeTruthy();
  });

  test("leaves mobile upload out of the menu when the scanner is off", async () => {
    mocks.config = { enableMobileScanner: false };
    renderCard();
    await openMoreOptions();
    await screen.findByRole("menuitem", { name: "Upload from computer" });
    expect(
      screen.queryByRole("menuitem", { name: "Upload from Mobile" }),
    ).toBeNull();
  });
});
