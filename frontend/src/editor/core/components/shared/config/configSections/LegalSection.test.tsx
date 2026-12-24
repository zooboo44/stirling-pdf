// @vitest-environment jsdom
import { render, screen } from "@testing-library/react";
import { MantineProvider } from "@mantine/core";
import { beforeEach, expect, it, vi } from "vitest";
import LegalSection from "@editor/components/shared/config/configSections/LegalSection";
import type { AppConfig } from "@editor/types/appConfig";

const state = vi.hoisted(() => ({ config: {} as AppConfig }));
vi.mock("@editor/contexts/AppConfigContext", () => ({
  useAppConfig: () => ({ config: state.config }),
}));
vi.mock("@editor/hooks/useFooterInfo", () => ({
  useFooterInfo: () => ({ footerInfo: null }),
}));
vi.mock("@editor/hooks/useCookieConsent", () => ({
  useCookieConsent: () => ({ showCookiePreferences: vi.fn() }),
}));

beforeEach(() => {
  state.config = {};
});

function show() {
  render(
    <MantineProvider>
      <LegalSection />
    </MantineProvider>,
  );
}

it("links only to the documents the server configures", () => {
  state.config = {
    privacyPolicy: "https://example.com/privacy",
    termsAndConditions: " ",
  };
  show();
  expect(
    screen.getAllByRole("link").map((link) => link.getAttribute("href")),
  ).toEqual(["https://example.com/privacy"]);
});

it("shows nothing without documents or analytics", () => {
  show();
  expect(screen.queryByText("settings.legal.label")).not.toBeInTheDocument();
});

it("still offers the cookie choices when no document is configured", () => {
  state.config = { enableAnalytics: true };
  show();
  expect(
    screen.getByRole("button", {
      name: "settings.legal.cookiePreferences.manage",
    }),
  ).toBeInTheDocument();
  expect(screen.queryByRole("link")).not.toBeInTheDocument();
});
