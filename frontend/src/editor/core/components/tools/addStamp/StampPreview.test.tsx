// @vitest-environment jsdom
import { MantineProvider } from "@mantine/core";
import { render, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import StampPreview from "@editor/components/tools/addStamp/StampPreview";
import { defaultParameters } from "@editor/components/tools/addStamp/useAddStampParameters";
import { createStirlingFile } from "@editor/types/fileContext";
import { pdfFile, servePdfs } from "@editor/tests/utils/protectedPdfFixtures";

const pdfjs = vi.hoisted(() => ({ getDocument: vi.fn() }));
const thumbnails = vi.hoisted(() => ({ requestThumbnail: vi.fn() }));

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
vi.mock("@editor/hooks/useThumbnailGeneration", () => ({
  useThumbnailGeneration: () => thumbnails,
}));

const REPORT = "%PDF-1.7 landscape report";
const LANDSCAPE = { width: 792, height: 612 };
const qrStamp = {
  ...defaultParameters,
  stampType: "qr" as const,
  stampText: "https://stirlingpdf.com",
};

let containerWidth: ReturnType<typeof vi.spyOn>;

function renderPreview(file: File) {
  return render(
    <MantineProvider>
      <StampPreview
        parameters={qrStamp}
        onParameterChange={vi.fn()}
        file={file}
      />
    </MantineProvider>,
  );
}

async function expectPageShape(
  container: HTMLElement,
  page: { width: number; height: number },
) {
  await waitFor(() =>
    expect(
      container.querySelector<HTMLElement>('[style*="aspect-ratio"]')?.style
        .aspectRatio,
    ).toBe(`${page.width / page.height} / 1`),
  );
}

beforeEach(() => {
  pdfjs.getDocument.mockReset();
  thumbnails.requestThumbnail.mockReset();
  thumbnails.requestThumbnail.mockResolvedValue(null);
  containerWidth = vi
    .spyOn(Element.prototype, "clientWidth", "get")
    .mockReturnValue(300);
});
afterEach(() => containerWidth.mockRestore());

describe("StampPreview", () => {
  it("lays the stamp out in the shape of the page", async () => {
    const file = createStirlingFile(pdfFile(REPORT));
    pdfjs.getDocument.mockImplementation(
      servePdfs({ text: REPORT, page: LANDSCAPE }),
    );

    const { container } = renderPreview(file);

    await expectPageShape(container, LANDSCAPE);
  });
});
