// @vitest-environment jsdom
import { fireEvent, render, screen } from "@testing-library/react";
import { MantineProvider } from "@mantine/core";
import { describe, expect, it, vi } from "vitest";
import { PdfProtectionStatus } from "@editor/components/viewer/PdfProtectionStatus";
import { createStirlingFile } from "@editor/types/fileContext";
import {
  pdfFile,
  rememberSessionPassword,
} from "@editor/tests/utils/protectedPdfFixtures";

vi.mock("@editor/services/apiClient", () => ({
  default: { post: vi.fn(), get: vi.fn() },
}));
vi.mock("@editor/contexts/FileContext", () => ({
  useFileActions: () => ({ actions: {} }),
}));
vi.mock("@editor/contexts/ToolWorkflowContext", () => ({
  useToolWorkflowActions: () => ({ handleToolSelect: vi.fn() }),
}));
vi.mock("react-i18next", () => ({
  initReactI18next: { type: "3rdParty", init: vi.fn() },
  useTranslation: () => ({
    t: (key: string, fallback?: string) => fallback ?? key,
  }),
}));

function show() {
  const file = createStirlingFile(pdfFile("%PDF-1.7 locked"));
  rememberSessionPassword(file, "secret");
  render(
    <MantineProvider>
      <PdfProtectionStatus file={file} />
    </MantineProvider>,
  );
}

describe("PdfProtectionStatus on a password-protected PDF", () => {
  it("shows a status line and opens the protection dialog", async () => {
    show();
    expect(screen.getByRole("status")).toHaveTextContent("Protected PDF");
    fireEvent.click(screen.getByText("Manage protection"));
    expect(await screen.findByText("Password to open")).toBeInTheDocument();
  });
});
