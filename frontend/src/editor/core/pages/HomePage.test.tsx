// @vitest-environment jsdom
import type { ReactNode } from "react";
import { render, screen } from "@testing-library/react";
import { MantineProvider } from "@mantine/core";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, expect, it, vi } from "vitest";
import HomePage from "@editor/pages/HomePage";

const state = vi.hoisted(() => ({
  mobile: false,
  workbench: "viewer",
  actions: {
    viewDerivedFromPathRef: { current: "/editor" },
    setWorkbench: vi.fn(),
    setToolAndWorkbench: vi.fn(),
  },
  workflow: {
    selectedTool: null,
    selectedToolKey: null,
    readerMode: false,
    setReaderMode: vi.fn(),
    setLeftPanelView: vi.fn(),
    handleToolSelect: vi.fn(),
    handleBackToTools: vi.fn(),
    toolAvailability: {},
    customWorkbenchViews: [],
    toolRegistry: {},
  },
}));

vi.mock("@editor/hooks/useIsMobile", () => ({
  useIsMobile: () => state.mobile,
  useIsTouch: () => false,
}));
vi.mock("@editor/contexts/ToolWorkflowContext", () => ({
  useToolWorkflow: () => state.workflow,
}));
vi.mock("@editor/contexts/NavigationContext", () => ({
  useNavigationState: () => ({ workbench: state.workbench }),
  useNavigationActions: () => ({ actions: state.actions }),
  useNavigationGuard: () => ({ requestNavigation: vi.fn() }),
}));
vi.mock("@editor/contexts/SidebarContext", () => ({
  useSidebarContext: () => ({ sidebarRefs: {} }),
}));
vi.mock("@editor/contexts/AppConfigContext", () => ({
  useAppConfig: () => ({ config: {} }),
}));
vi.mock("@editor/contexts/PreferencesContext", () => ({
  usePreferences: () => ({ preferences: { defaultStartupView: "tools" } }),
}));
vi.mock("@editor/contexts/file/fileHooks", () => ({
  useFileContext: () => ({ activeFiles: [] }),
}));
vi.mock("@editor/contexts/ViewerContext", () => ({
  useViewer: () => ({
    searchInterfaceActions: {},
    setActiveFileIndex: vi.fn(),
  }),
}));
vi.mock("@editor/contexts/QuickNavHostContext", () => ({
  useQuickNavHost: () => null,
}));
vi.mock("@editor/hooks/useDocumentMeta", () => ({ useDocumentMeta: vi.fn() }));
vi.mock("@editor/hooks/useBaseUrl", () => ({
  useBaseUrl: () => "http://localhost",
}));
vi.mock("@editor/components/shared/quickNav/QuickNavHostBridge", () => ({
  QuickNavHostBridge: () => null,
}));
vi.mock("@editor/components/shared/signing/SignMenu", () => ({
  SignMenu: ({ children }: { children: ReactNode }) => children,
}));
vi.mock("@editor/components/FileManager", () => ({ default: () => null }));
vi.mock("@editor/components/shared/FileSidebar", () => ({
  default: () => null,
}));
vi.mock("@editor/components/shared/MobileUploadModal", () => ({
  default: () => null,
}));
vi.mock("@editor/components/viewer/readerRail/ReaderRail", () => ({
  ReaderRail: () => null,
}));
vi.mock("@editor/components/viewer/readerRail/ReaderSuperSearch", () => ({
  ReaderSuperSearch: () => null,
}));
vi.mock("@editor/components/tools/RightSidebar", () => ({
  default: () => null,
}));
vi.mock("@editor/contexts/FilesPageContext", () => ({
  FilesPageProvider: ({ children }: { children: ReactNode }) => children,
}));
vi.mock("@editor/components/layout/Workbench", () => ({ default: () => null }));

beforeEach(() => {
  // jsdom has no scrolling.
  Element.prototype.scrollTo = vi.fn();
  vi.clearAllMocks();
  state.mobile = false;
  state.workflow.toolRegistry = {};
  state.workflow.toolAvailability = {};
  state.actions.viewDerivedFromPathRef.current = "/editor";
});

function Page() {
  return (
    <MemoryRouter initialEntries={["/editor"]}>
      <MantineProvider env="test">
        <HomePage />
      </MantineProvider>
    </MemoryRouter>
  );
}

it.each([
  [true, false, true],
  [true, true, false],
  [false, false, false],
])(
  "shows Automate in the mobile bar only when usable (available: %s, hidden: %s)",
  (available, hiddenFromToolList, shown) => {
    state.mobile = true;
    state.workflow.toolRegistry = { automate: { hiddenFromToolList } };
    state.workflow.toolAvailability = { automate: { available } };
    render(<Page />);
    expect(
      screen.queryByRole("button", { name: "quickAccess.automate" }) !== null,
    ).toBe(shown);
  },
);
