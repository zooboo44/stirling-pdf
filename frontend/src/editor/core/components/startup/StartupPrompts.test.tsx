// @vitest-environment jsdom
import {
  act,
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react";
import {
  afterEach,
  beforeEach,
  describe,
  expect,
  it,
  vi,
  type Mock,
} from "vitest";
import { MemoryRouter, useNavigate } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MantineProvider } from "@mantine/core";
import {
  AppConfigProvider,
  type AppConfig,
} from "@editor/contexts/AppConfigContext";
import { AppLayout } from "@editor/components/AppLayout";
import { AppRoot } from "@editor/components/layout/AppRoot";
import { BannerProvider } from "@editor/contexts/BannerContext";
import type { useAuth } from "@editor/auth/UseSession";

const h = vi.hoisted<{
  auth: Pick<ReturnType<typeof useAuth>, "user" | "loading" | "isAnonymous"> & {
    signOut: Mock;
  };
  get: Mock;
  post: Mock;
  tracking: Mock;
}>(() => ({
  auth: {
    user: { id: "admin" },
    loading: false,
    isAnonymous: false,
    signOut: vi.fn(),
  },
  get: vi.fn(),
  post: vi.fn(),
  tracking: vi.fn(),
}));
vi.mock("@editor/pages/HomePage", () => ({ default: () => null }));
vi.mock("@editor/pages/SettingsPage", () => ({ default: () => null }));
vi.mock("@editor/components/docs/DocsPage", () => ({ default: () => null }));
vi.mock("@editor/components/shared/NavigationWarningModal", () => ({
  default: () => null,
}));
vi.mock("@editor/auth/UseSession", () => ({ useAuth: () => h.auth }));
vi.mock("@editor/services/apiClient", () => ({
  default: { get: h.get, post: h.post },
}));
vi.mock("@editor/hooks/useCookieConsentInitialization", () => ({
  useCookieConsentInitialization: () => h.tracking(),
}));
vi.mock("@editor/hooks/useScarfTracking", () => ({
  useScarfTracking: () => {},
}));
vi.mock("@editor/hooks/usePosthogTracking", () => ({
  usePosthogTracking: () => {},
}));
let config: AppConfig;
let disclaimer: {
  enabled: boolean;
  showInAnonymousMode: boolean;
  content: string;
  format: string;
};
const clients: QueryClient[] = [];

function Navigation() {
  const navigate = useNavigate();
  return <button onClick={() => navigate("/settings")}>Go to settings</button>;
}

function TestApp({ path, client }: { path: string; client: QueryClient }) {
  return (
    <QueryClientProvider client={client}>
      <MantineProvider>
        <MemoryRouter initialEntries={[path]}>
          <AppConfigProvider>
            <BannerProvider>
              <AppLayout>
                <AppRoot />
                <Navigation />
              </AppLayout>
            </BannerProvider>
          </AppConfigProvider>
        </MemoryRouter>
      </MantineProvider>
    </QueryClientProvider>
  );
}

function renderAt(
  path: string,
  client = new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: 0 } },
  }),
) {
  clients.push(client);
  const view = render(<TestApp path={path} client={client} />);
  return {
    ...view,
    refresh: () => view.rerender(<TestApp path={path} client={client} />),
    client,
  };
}

describe("startup prompts", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    h.auth.signOut.mockReset();
    localStorage.clear();
    sessionStorage.clear();
    h.auth.user = { id: "admin" };
    h.auth.loading = false;
    h.auth.isAnonymous = false;
    config = { enableLogin: true, isAdmin: true, enableAnalytics: false };
    disclaimer = {
      enabled: false,
      showInAnonymousMode: false,
      content: "",
      format: "markdown",
    };
    h.get.mockImplementation(async (url: string) => {
      if (url === "/api/v1/config/app-config") return { data: { ...config } };
      if (url === "/api/v1/config/login-disclaimer")
        return { data: disclaimer };
      throw new Error(`Unexpected request: ${url}`);
    });
    h.post.mockImplementation(async () => {
      config = { ...config, enableAnalytics: false };
    });
  });

  afterEach(() => {
    cleanup();
    clients.splice(0).forEach((client) => client.clear());
  });

  it.each([
    "/editor",
    "/compress",
    "/settings/account",
    "/docs",
    "/share",
    "/share/token/extra",
    "/mobile-scanner/extra",
    "/login/extra",
  ])("asks an admin about analytics on direct entry to %s", async (path) => {
    config.enableAnalytics = null;
    renderAt(path);
    expect(
      await screen.findByRole("dialog", { name: "analytics.title" }),
    ).toBeVisible();
    expect(h.tracking).not.toHaveBeenCalled();
  });

  it("asks even when tours are bypassed", async () => {
    sessionStorage.setItem("onboarding::bypass-all", "true");
    config.enableAnalytics = null;
    renderAt("/editor?bypassOnboarding=true");
    expect(
      await screen.findByRole("dialog", { name: "analytics.title" }),
    ).toBeVisible();
  });

  it("asks after an interactive login without a reload", async () => {
    h.auth.user = null;
    config.enableAnalytics = null;
    const view = renderAt("/editor");
    await act(async () => {});
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    h.auth.user = { id: "admin" };
    view.refresh();
    expect(
      await screen.findByRole("dialog", { name: "analytics.title" }),
    ).toBeVisible();
  });

  it("does not ask people who are not admins", async () => {
    config.enableAnalytics = null;
    config.isAdmin = false;
    renderAt("/editor");
    await waitFor(() => expect(h.tracking).toHaveBeenCalled());
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });

  it.each(["/editor", "/share"])(
    "sequences analytics, agreement and cookie consent on %s",
    async (path) => {
      config.enableAnalytics = null;
      disclaimer = {
        enabled: true,
        showInAnonymousMode: false,
        content: "Company agreement",
        format: "markdown",
      };
      renderAt(path);
      expect(
        await screen.findByRole("dialog", { name: "analytics.title" }),
      ).toBeVisible();
      expect(screen.queryByText("Company agreement")).not.toBeInTheDocument();
      fireEvent.click(screen.getByRole("button", { name: "no" }));
      await waitFor(() =>
        expect(h.post).toHaveBeenCalledWith(
          "/api/v1/settings/update-enable-analytics",
          expect.any(FormData),
        ),
      );
      expect((h.post.mock.calls[0][1] as FormData).get("enabled")).toBe(
        "false",
      );
      expect(
        await screen.findByText("Company agreement", {}, { timeout: 5000 }),
      ).toBeVisible();
      expect(h.tracking).not.toHaveBeenCalled();
      fireEvent.click(
        screen.getByRole("button", { name: "loginAgreementAccept" }),
      );
      await waitFor(() => expect(h.tracking).toHaveBeenCalled());
    },
  );

  it("keeps the analytics prompt open when saving fails", async () => {
    config.enableAnalytics = null;
    h.post.mockRejectedValueOnce(new Error("Could not save"));
    renderAt("/editor");
    await screen.findByRole("dialog", { name: "analytics.title" });
    fireEvent.click(screen.getByRole("button", { name: "no" }));
    expect(await screen.findByText("Could not save")).toBeVisible();
    expect(h.tracking).not.toHaveBeenCalled();
  });

  it("reads the shared app config on entering an app instead of fetching it again", async () => {
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false, gcTime: 0 } },
    });
    client.setQueryData(["editor", "appConfig"], { ...config });
    renderAt("/editor", client);
    await waitFor(() => expect(h.tracking).toHaveBeenCalled());
    expect(h.get).not.toHaveBeenCalledWith(
      "/api/v1/config/app-config",
      expect.anything(),
    );
  });

  it("preserves agreement acceptance when changing apps or reloading", async () => {
    disclaimer = {
      enabled: true,
      showInAnonymousMode: false,
      content: "Company agreement",
      format: "markdown",
    };
    const editor = renderAt("/editor");
    await screen.findByText("Company agreement");
    fireEvent.click(
      screen.getByRole("button", { name: "loginAgreementAccept" }),
    );
    await waitFor(() => expect(h.tracking).toHaveBeenCalled());
    editor.unmount();
    h.tracking.mockClear();
    renderAt("/settings");
    await waitFor(() => expect(h.tracking).toHaveBeenCalled());
    expect(screen.queryByText("Company agreement")).not.toBeInTheDocument();
  });

  it("starts tracking straight away on a login-disabled server", async () => {
    config.enableLogin = false;
    h.auth.user = null;
    renderAt("/editor");
    await waitFor(() => expect(h.tracking).toHaveBeenCalled());
  });

  it("does not initialize consent while declining the login agreement", async () => {
    disclaimer = {
      enabled: true,
      showInAnonymousMode: false,
      content: "Company agreement",
      format: "markdown",
    };
    h.auth.signOut.mockReturnValue(new Promise(() => {}));
    renderAt("/editor");
    await screen.findByText("Company agreement");
    fireEvent.click(
      screen.getByRole("button", { name: "loginAgreementDecline" }),
    );
    await act(async () => {});
    expect(h.auth.signOut).toHaveBeenCalled();
    expect(h.tracking).not.toHaveBeenCalled();
  });
});
