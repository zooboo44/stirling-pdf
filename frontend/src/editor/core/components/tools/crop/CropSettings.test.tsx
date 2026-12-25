// @vitest-environment jsdom
import { MantineProvider } from "@mantine/core";
import { render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import CropSettings from "@editor/components/tools/crop/CropSettings";
import { useCropParameters } from "@editor/hooks/tools/crop/useCropParameters";
import { mantineTheme } from "@editor/theme/mantineTheme";
import {
  createStirlingFile,
  type StirlingFile,
} from "@editor/types/fileContext";
import { pdfFile, servePdfs } from "@editor/tests/utils/protectedPdfFixtures";

const pdfjs = vi.hoisted(() => ({ getDocument: vi.fn() }));
const workspace = vi.hoisted(() => ({
  files: [] as unknown[],
  fileStubs: [] as unknown[],
}));

vi.mock("pdfjs-dist/legacy/build/pdf.mjs", () => ({
  GlobalWorkerOptions: {},
  getDocument: pdfjs.getDocument,
}));
vi.mock("@editor/services/apiClient", () => ({
  default: { post: vi.fn(), get: vi.fn() },
}));
vi.mock("@editor/utils/thumbnailUtils", () => ({
  generateThumbnailForFile: async () => "",
}));
vi.mock("@editor/contexts/ViewerContext", () => ({
  useViewer: () => ({ activeFileIndex: 0 }),
}));
vi.mock("@editor/contexts/NavigationContext", () => ({
  useNavigationState: () => ({ workbench: "viewer" }),
}));
vi.mock("@editor/contexts/FileContext", () => ({
  useAllFiles: () => workspace,
}));

const REPORT = "%PDF-1.7 landscape report";
const LANDSCAPE = { width: 792, height: 612 };

function show(file: StirlingFile) {
  workspace.files = [file];
  workspace.fileStubs = [
    { id: file.fileId, name: file.name, thumbnailUrl: "page.png" },
  ];
}

function Crop() {
  const parameters = useCropParameters();
  return <CropSettings parameters={parameters} />;
}

function renderCrop() {
  return render(
    <MantineProvider theme={mantineTheme}>
      <Crop />
    </MantineProvider>,
  );
}

async function expectCropSize(width: string, height: string) {
  await waitFor(() =>
    expect(screen.getByLabelText("crop.coordinates.width.label")).toHaveValue(
      width,
    ),
  );
  expect(screen.getByLabelText("crop.coordinates.height.label")).toHaveValue(
    height,
  );
}

beforeEach(() => {
  pdfjs.getDocument.mockReset();
});

describe("CropSettings", () => {
  it("starts from the full size of the page", async () => {
    const file = createStirlingFile(pdfFile(REPORT));
    show(file);
    pdfjs.getDocument.mockImplementation(
      servePdfs({ text: REPORT, page: LANDSCAPE }),
    );

    renderCrop();

    await expectCropSize("792", "612");
  });
});
