// @vitest-environment jsdom
import { createContext } from "react";
import { afterEach, beforeEach, describe, expect, test, vi } from "vitest";
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from "@testing-library/react";
import { MantineProvider } from "@mantine/core";
import AddAttachments from "@editor/tools/AddAttachments";
import {
  clearPdfAccess,
  rememberPdfAccess,
} from "@editor/services/pdfAccessService";
import {
  createNewStirlingFileStub,
  createStirlingFile,
  type FileContextState,
  type StirlingFile,
  type StirlingFileStub,
} from "@editor/types/fileContext";
import { createTestStirlingFile } from "@editor/tests/utils/testFileHelpers";

const workspace = {
  files: [] as StirlingFile[],
  fileStubs: [] as StirlingFileStub[],
};
const selectors = {
  getStirlingFileStub: (id: string) =>
    workspace.fileStubs.find((stub) => stub.id === id),
};
const listAttachments = vi.hoisted(() => vi.fn());
const extractAttachments = vi.hoisted(() => vi.fn());
const downloadFileWithPolicy = vi.hoisted(() => vi.fn());

vi.mock("@editor/services/apiClient", () => ({
  default: { post: vi.fn(), get: vi.fn() },
}));
vi.mock("@editor/services/attachmentService", () => ({
  listAttachments,
  applyBatchAttachmentOps: vi.fn(),
  extractAttachments,
  extractSingleAttachment: vi.fn(),
  parseBlobError: vi.fn(async () => "failed"),
}));
vi.mock("@editor/services/pdfAccessService", async (importOriginal) => ({
  ...(await importOriginal<
    typeof import("@editor/services/pdfAccessService")
  >()),
  inspectLocalPdfAccess: vi.fn(async () => ({ signed: false })),
}));
vi.mock("@editor/services/exportWithPolicy", () => ({
  downloadFileWithPolicy,
}));
vi.mock("@editor/utils/thumbnailUtils", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@editor/utils/thumbnailUtils")>()),
  generateThumbnailForFile: vi.fn(async () => ""),
}));
vi.mock("@editor/contexts/FileContext", () => ({
  useAllFiles: () => ({
    ...workspace,
    fileIds: workspace.files.map((file) => file.fileId),
  }),
  useFileContext: () => ({ selectors, actions: {} }),
  useFileSelectors: () => selectors,
  useFileSelector: <T,>(select: (state: FileContextState) => T) =>
    select({ files: { ids: [], byId: {} } } as unknown as FileContextState),
  useFileActions: () => ({ actions: {} }),
  useFileSelection: () => ({ setSelectedFiles: vi.fn() }),
  useFileManagement: () => ({ reorderFiles: vi.fn() }),
}));
vi.mock("@editor/contexts/file/fileHooks", () => ({
  useFileContext: () => ({ addFiles: vi.fn() }),
}));
vi.mock("@editor/contexts/ViewerContext", () => ({
  ViewerContext: createContext(null),
  useViewer: () => ({ activeFileIndex: 0 }),
}));
vi.mock("@editor/contexts/NavigationContext", () => ({
  useNavigationState: () => ({ workbench: "fileEditor" }),
  useNavigationActions: () => ({ actions: {} }),
}));
vi.mock("@editor/contexts/ToolWorkflowContext", () => ({
  useToolWorkflowActions: () => ({ handleToolSelect: vi.fn() }),
  useToolWorkflow: () => ({ selectedTool: null }),
}));
vi.mock("@editor/contexts/PreferencesContext", () => ({
  usePreferences: () => ({ preferences: {} }),
}));
vi.mock("@editor/contexts/FilesModalContext", () => ({
  useFilesModalContext: () => ({}),
}));
vi.mock("@editor/hooks/useFileManager", () => ({
  useFileManager: () => ({ loadRecentFiles: async () => [] }),
}));
vi.mock("@editor/hooks/useEndpointConfig", () => ({
  useEndpointEnabled: () => ({ enabled: true, loading: false }),
}));
vi.mock("@editor/hooks/useBackendHealth", () => ({
  useBackendHealth: () => ({ isOnline: true }),
}));
vi.mock("react-i18next", () => ({
  initReactI18next: { type: "3rdParty", init: vi.fn() },
  useTranslation: () => ({
    t: (key: string, fallback?: string, options?: Record<string, unknown>) =>
      (fallback ?? key).replace(/\{\{(\w+)\}\}/g, (_, name) =>
        String(options?.[name]),
      ),
  }),
}));

function pdf(name: string, content: string): StirlingFile {
  return createStirlingFile(
    new File([content], name, { type: "application/pdf" }),
  );
}

function passwordProtectedPdf(name: string): StirlingFile {
  const file = pdf(name, "%PDF-1.7 encrypted");
  rememberPdfAccess(file, {
    password: "",
    encrypted: true,
    signed: false,
    ownerAuthenticated: false,
    permissions: -4,
    pageCount: 1,
  });
  return file;
}

function openWorkspace(files: StirlingFile[], encrypted: StirlingFile[] = []) {
  workspace.files = files;
  workspace.fileStubs = files.map((file) => {
    const stub = createNewStirlingFileStub(file, file.fileId);
    if (encrypted.includes(file))
      stub.processedFile = { pages: [], isEncrypted: true };
    return stub;
  });
}

function renderTool() {
  return render(
    <MantineProvider>
      <AddAttachments />
    </MantineProvider>,
  );
}

beforeEach(() => {
  listAttachments.mockReset();
  listAttachments.mockResolvedValue([]);
  extractAttachments.mockReset();
  downloadFileWithPolicy.mockReset();
});

afterEach(() => {
  cleanup();
  clearPdfAccess();
});

describe("Manage Attachments file eligibility", () => {
  test("lists a password-protected PDF as unavailable until its password is removed", async () => {
    const locked = passwordProtectedPdf("locked.pdf");
    const plain = createTestStirlingFile("plain.pdf");
    openWorkspace([locked, plain], [locked]);

    renderTool();

    const unavailable = await screen.findByRole("listitem");
    expect(unavailable).toHaveTextContent("locked.pdf");
    expect(
      within(unavailable).getByRole("button", { name: /remove/i }),
    ).toBeInTheDocument();
  });
});

describe("Manage Attachments downloads", () => {
  test("extracts the document's attachments into one archive", async () => {
    const file = pdf("report.pdf", "%PDF-1.7");
    listAttachments.mockResolvedValue([{ filename: "minutes.txt", size: 3 }]);
    extractAttachments.mockResolvedValue(new Blob(["zip"]));
    openWorkspace([file]);

    renderTool();

    fireEvent.click(await screen.findByRole("button", { name: "Extract all" }));

    await waitFor(() =>
      expect(downloadFileWithPolicy).toHaveBeenCalledWith(
        expect.objectContaining({ filename: "report_attachments.zip" }),
      ),
    );
    expect(extractAttachments.mock.calls[0][0]).toBe(file);
  });
});
