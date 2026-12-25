// @vitest-environment jsdom
import { fireEvent, render, screen } from "@testing-library/react";
import { MantineProvider } from "@mantine/core";
import { expect, it, vi } from "vitest";
import {
  FileItem,
  splitFileName,
} from "@editor/components/shared/FileSidebarFileItem";
import type { FileId } from "@editor/types/file";

vi.mock("@editor/hooks/useLazyThumbnail", () => ({
  useLazyThumbnail: () => undefined,
}));

const fileId = "file-1" as FileId;

function renderItem(props: Partial<Parameters<typeof FileItem>[0]> = {}) {
  render(
    <MantineProvider>
      <FileItem
        fileId={fileId}
        name="Q3 Board Pack.pdf"
        isSelected={false}
        isActive={false}
        isViewedInViewer={false}
        onClick={vi.fn()}
        onEyeClick={vi.fn()}
        {...props}
      />
    </MantineProvider>,
  );
}

function openMenu() {
  fireEvent.click(screen.getByLabelText("fileSidebar.fileItem.moreActions"));
}

// The menu is portaled, but React still bubbles its keys up to the item.
it("selects on Enter only when the item itself has focus", async () => {
  const onClick = vi.fn();
  renderItem({
    onClick,
    hasVersionHistory: true,
    onVersionHistory: vi.fn(),
  });
  openMenu();
  onClick.mockClear();

  fireEvent.keyDown(
    await screen.findByText("fileSidebar.fileItem.versionHistory"),
    { key: "Enter" },
  );
  expect(onClick).not.toHaveBeenCalled();

  fireEvent.keyDown(document.querySelector(".file-sidebar-file-item")!, {
    key: "Enter",
  });
  expect(onClick).toHaveBeenCalledWith(fileId);
});

// The tail is what stays visible when a long name is cut, so it must carry the
// extension and the end of the name, where similar files usually differ.
it("keeps the extension and the end of the name in the tail", () => {
  expect(splitFileName("Quarterly report final v3.pdf")).toEqual([
    "Quarterly report fi",
    "nal v3.pdf",
  ]);
  expect(splitFileName("notes")).toEqual(["", "notes"]);
  // The cut would land inside the emoji's two halves; it moves back to keep it whole.
  expect(splitFileName("report😀12345.pdf")).toEqual(["report", "😀12345.pdf"]);
  expect(splitFileName("README")).toEqual(["", "README"]);
  expect(splitFileName("Minutes 2024.03.14 board meeting")).toEqual([
    "Minutes 2024.03.14 board m",
    "eeting",
  ]);
});
