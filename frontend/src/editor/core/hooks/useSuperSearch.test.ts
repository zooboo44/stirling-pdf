import React from "react";
import { describe, expect, it, vi } from "vitest";

vi.mock("react-router-dom", () => ({
  useNavigate: vi.fn(),
}));

vi.mock("@editor/contexts/ToolWorkflowContext", () => ({
  useToolWorkflow: vi.fn(),
}));

vi.mock("@editor/contexts/NavigationContext", () => ({
  useNavigationActions: vi.fn(),
}));

vi.mock("@editor/contexts/ViewerContext", () => ({
  ViewerContext: React.createContext(null),
}));

vi.mock("@editor/contexts/AppConfigContext", () => ({
  useAppConfig: vi.fn(),
}));

vi.mock("@editor/contexts/file/fileHooks", () => ({
  useFileActions: vi.fn(),
}));

vi.mock("@editor/auth/UseSession", () => ({
  useAuth: vi.fn(() => ({
    isAdmin: false,
    role: null,
  })),
}));

vi.mock("@editor/services/fileStorage", () => ({
  fileStorage: {
    getLeafStirlingFileStubs: vi.fn(),
  },
}));

vi.mock("@editor/data/settingsSearchIndex", () => ({
  SETTINGS_SEARCH_INDEX: [
    {
      section: "email",
      anchor: "smtp-host",
      labelKey: "settings.email.smtpHost",
      labelFallback: "SMTP host",
      keywords: ["smtp"],
    },
  ],
}));

vi.mock("@editor/data/settingsSectionRegistry", () => ({
  SETTINGS_SECTION_REGISTRY: [
    {
      key: "general",
      labelKey: "settings.general.title",
      labelFallback: "General",
      keywords: ["general"],
    },
    {
      key: "email",
      labelKey: "settings.email.title",
      labelFallback: "Email",
      keywords: ["mail"],
      requiresLogin: true,
    },
    {
      key: "admin",
      labelKey: "settings.admin.title",
      labelFallback: "Admin",
      keywords: ["admin"],
      adminArea: true,
    },
  ],
}));

vi.mock("@editor/data/settingsContentSearch", () => ({
  findSettingsContentMatch: vi.fn((section: string, query: string) => {
    if (query === "smtp" && (section === "general" || section === "email")) {
      return { section, query };
    }
    return null;
  }),
  buildMatchSnippet: vi.fn(
    (_match: unknown, query: string) => `Match: ${query}`,
  ),
}));

import type { TFunction } from "i18next";
import {
  assembleSuperSearchGroups,
  rankAccessibilityResults,
  rankSettingsResults,
  rankToolResults,
} from "@editor/hooks/useSuperSearch";

const t = ((key: string, fallback?: string) =>
  fallback ?? key) as unknown as TFunction;

describe("useSuperSearch helpers", () => {
  it("drops empty groups and preserves the requested group order", () => {
    const groups = assembleSuperSearchGroups(
      {
        tools: [
          {
            key: "tool:rotate",
            group: "tools",
            title: "Rotate",
            score: 60,
            onSelect: vi.fn(),
          },
        ],
        settings: [
          {
            key: "settings:people",
            group: "settings",
            title: "People",
            score: 70,
            onSelect: vi.fn(),
          },
        ],
      },
      t,
      ["settings", "files", "tools"],
    );

    expect(groups.map((group) => group.id)).toEqual(["settings", "tools"]);
    expect(groups.map((group) => group.label)).toEqual(["Settings", "Tools"]);
  });

  it("finds a review action by what it fixes and opens the review there", () => {
    const openAccessibility = vi.fn();

    const results = rankAccessibilityResults("alt text", t, openAccessibility);

    expect(results[0]).toMatchObject({
      key: "accessibility:image",
      group: "tools",
      title: "Describe the images",
      subtitle: "PDF accessibility",
    });
    void results[0]?.onSelect();
    expect(openAccessibility).toHaveBeenCalledWith({
      kind: "review",
      start: "image",
    });
  });

  it("opens auto-tagging as a tagging of every page", () => {
    const openAccessibility = vi.fn();

    const [first] = rankAccessibilityResults("auto-tag", t, openAccessibility);
    void first?.onSelect();

    expect(openAccessibility).toHaveBeenCalledWith({
      kind: "review",
      start: "untagged",
      autoTag: true,
    });
  });

  it("opens a document setting at its control in the report", () => {
    const openAccessibility = vi.fn();

    const [first] = rankAccessibilityResults(
      "document title",
      t,
      openAccessibility,
    );
    void first?.onSelect();

    expect(openAccessibility).toHaveBeenCalledWith({
      kind: "report",
      control: "documentTitle",
    });
  });

  it("prefers row-level setting hits and skips duplicate content matches", () => {
    const openSettings = vi.fn();

    const results = rankSettingsResults(
      "smtp",
      t,
      {
        isAdmin: false,
        loginEnabled: true,
      },
      openSettings,
    );

    expect(results.map((result) => result.key)).toEqual([
      "setting:email:smtp-host",
      "setting-content:general",
    ]);

    void results[0]?.onSelect();
    expect(openSettings).toHaveBeenCalledWith("email", "smtp-host");
  });

  it("keeps gated settings hidden while app config is unresolved", () => {
    const results = rankSettingsResults("admin", t, null, vi.fn());

    expect(results).toEqual([]);
  });

  it("offers admin sections to administrators only", () => {
    const keys = (isAdmin: boolean) =>
      rankSettingsResults(
        "admin",
        t,
        { isAdmin, loginEnabled: true },
        vi.fn(),
      ).map((result) => result.key);
    expect(keys(true)).toEqual(["setting-section:admin"]);
    expect(keys(false)).toEqual([]);
  });

  it("leaves tools kept out of the tool list out of search", () => {
    const registry = {
      automate: { name: "Automate", component: vi.fn() },
    } as unknown as Parameters<typeof rankToolResults>[0];
    const keys = () =>
      rankToolResults(registry, "automate", vi.fn()).map((r) => r.key);
    expect(keys()).toEqual(["tool:automate"]);
    registry.automate!.hiddenFromToolList = true;
    expect(keys()).toEqual([]);
  });
});
