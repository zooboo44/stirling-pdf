// @vitest-environment jsdom
import { render, renderHook, screen } from "@testing-library/react";
import { MantineProvider } from "@mantine/core";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { WorkbenchBarButtonWithAction } from "@editor/hooks/useWorkbenchBarButtons";
import { useViewerWorkbenchBarButtons } from "@editor/components/viewer/useViewerWorkbenchBarButtons";

const state = vi.hoisted(() => ({
  registered: [] as WorkbenchBarButtonWithAction[],
}));

vi.mock("@editor/hooks/useWorkbenchBarButtons", () => ({
  useWorkbenchBarButtons: (buttons: WorkbenchBarButtonWithAction[]) => {
    state.registered = buttons;
  },
}));
vi.mock("@editor/contexts/ViewerContext", () => ({
  useViewer: () => ({
    activeFileId: "file-1",
    isThumbnailSidebarVisible: false,
    isBookmarkSidebarVisible: false,
    isAttachmentSidebarVisible: false,
    isLayerSidebarVisible: false,
    hasLayers: false,
    isCommentsSidebarVisible: false,
    toggleCommentsSidebar: vi.fn(),
    isSearchInterfaceVisible: false,
    registerImmediatePanUpdate: () => () => undefined,
    panActions: { disablePan: vi.fn() },
  }),
}));
vi.mock("@editor/contexts/SidebarContext", () => ({
  useSidebarContext: () => ({ sidebarRefs: {} }),
  useOptionalSidebarContext: () => null,
}));
vi.mock("@editor/hooks/useWorkbenchBarTooltipSide", () => ({
  useWorkbenchBarTooltipSide: () => ({ position: "left" }),
}));
vi.mock("@editor/contexts/ToolWorkflowContext", () => ({
  useToolWorkflow: () => ({
    handleToolSelect: vi.fn(),
    handleToolSelectForced: vi.fn(),
    handleBackToTools: vi.fn(),
    clearToolSelection: vi.fn(),
    setLeftPanelView: vi.fn(),
    setReaderMode: vi.fn(),
    readerMode: false,
    toolRegistry: {},
  }),
  useToolWorkflowActions: () => ({
    handleToolSelect: vi.fn(),
    handleToolSelectForced: vi.fn(),
  }),
}));
vi.mock("@editor/contexts/NavigationContext", () => ({
  useNavigationState: () => ({ selectedTool: "pdfTextEditor" }),
  useNavigationActions: () => ({ actions: { requestNavigation: vi.fn() } }),
  useNavigationGuard: () => ({ requestNavigation: vi.fn() }),
}));
vi.mock("@editor/contexts/RedactionContext", () => ({
  useRedaction: () => ({ redactionsApplied: false, activeType: null }),
  useRedactionMode: () => ({ pendingCount: 0 }),
}));
vi.mock("@editor/components/viewer/useViewerReadAloud", () => ({
  useViewerReadAloud: () => ({
    isReadingAloud: false,
    speechRate: 1,
    speechLanguage: "en-US",
    speechVoice: null,
    supportedLanguageCodes: new Set<string>(),
    handleReadAloud: vi.fn(),
    handleSpeechRateChange: vi.fn(),
    handleSpeechLanguageChange: vi.fn(),
  }),
}));

beforeEach(() => {
  state.registered = [];
  vi.stubGlobal("speechSynthesis", {});
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("useViewerWorkbenchBarButtons", () => {
  it("registers the viewer controls enabled, Edit Text among them", () => {
    renderHook(() => useViewerWorkbenchBarButtons());
    expect(state.registered.length).toBeGreaterThan(0);
    expect(state.registered.some((button) => button.disabled)).toBe(false);
    const editText = state.registered.find((b) => b.id === "viewer-edit-text");
    render(
      <MantineProvider>
        {editText?.render?.({
          id: "viewer-edit-text",
          disabled: false,
          allButtonsDisabled: false,
          triggerAction: vi.fn(),
          active: true,
        })}
      </MantineProvider>,
    );
    expect(screen.getByTestId("viewer-edit-text")).toBeEnabled();
  });
});
