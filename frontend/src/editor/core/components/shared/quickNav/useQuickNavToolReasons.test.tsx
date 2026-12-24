// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach } from "vitest";
import { renderHook } from "@testing-library/react";
import { useQuickNavToolReasons } from "@editor/components/shared/quickNav/useQuickNavToolReasons";

const h = vi.hoisted(() => ({
  endpointStatus: {} as Record<string, boolean>,
  endpointDetails: {} as Record<string, { reason?: string }>,
  loading: false,
  hideUnavailableTools: false,
}));

vi.mock("@editor/hooks/useEndpointConfig", () => ({
  useMultipleEndpointsEnabled: () => ({
    endpointStatus: h.endpointStatus,
    endpointDetails: h.endpointDetails,
    loading: h.loading,
    error: null,
    refetch: async () => {},
  }),
}));

vi.mock("@editor/contexts/PreferencesContext", () => ({
  usePreferences: () => ({
    preferences: { hideUnavailableTools: h.hideUnavailableTools },
  }),
}));

vi.mock("react-i18next", () => ({
  useTranslation: () => ({
    t: (_key: string, fallback?: string) => fallback ?? _key,
  }),
}));

describe("useQuickNavToolReasons", () => {
  beforeEach(() => {
    window.localStorage.clear();
    h.endpointStatus = {};
    h.endpointDetails = {};
    h.loading = false;
    h.hideUnavailableTools = false;
  });

  const reasons = () => renderHook(() => useQuickNavToolReasons()).result;

  it("admits it does not know rather than reporting nothing wrong", () => {
    h.loading = true;
    h.endpointStatus = { automate: false };

    expect(reasons().current.reasons).toBeNull();
  });

  it("reports what it last knew while the answer is being fetched again", () => {
    // Each app has its own query cache, and a reload has none at all.
    h.endpointStatus = { automate: false };
    h.endpointDetails = { automate: { reason: "CONFIG" } };
    renderHook(() => useQuickNavToolReasons());

    h.loading = true;
    h.endpointStatus = {};
    h.endpointDetails = {};

    const { result } = renderHook(() => useQuickNavToolReasons());
    expect(result.current.reasons?.automate).toBe(
      "Disabled by server administrator",
    );
  });

  it("forgets a reason once the server stops reporting it", () => {
    h.endpointStatus = { automate: false };
    h.endpointDetails = { automate: { reason: "CONFIG" } };
    renderHook(() => useQuickNavToolReasons());

    h.endpointStatus = { automate: true };
    h.endpointDetails = {};
    expect(reasons().current.reasons).toEqual({});

    // The cleared state, not the old reason, is what a reload reads back.
    h.loading = true;
    expect(reasons().current.reasons).toEqual({});
  });

  it("says nothing about an endpoint the server reports as available", () => {
    h.endpointStatus = { automate: true };

    expect(reasons().current.reasons).toEqual({});
  });

  it("blames the administrator when the endpoint was turned off by config", () => {
    h.endpointStatus = { automate: false };
    h.endpointDetails = { automate: { reason: "CONFIG" } };

    const { result } = renderHook(() => useQuickNavToolReasons());
    // The tool picker's label with its trailing colon stripped.
    expect(result.current.reasons?.automate).toBe(
      "Disabled by server administrator",
    );
  });

  it("blames the missing dependency when that is what the server said", () => {
    h.endpointStatus = { automate: false };
    h.endpointDetails = { automate: { reason: "DEPENDENCY" } };

    const { result } = renderHook(() => useQuickNavToolReasons());
    expect(result.current.reasons?.automate).toBe(
      "Unavailable - required tool missing on server",
    );
  });

  it("leaves unavailable entries off instead of greying them while tools are hidden", () => {
    h.hideUnavailableTools = true;
    h.endpointStatus = { automate: false, sign: false };
    h.endpointDetails = {
      automate: { reason: "CONFIG" },
      sign: { reason: "DEPENDENCY" },
    };

    const { current } = reasons();
    expect(current.reasons).toEqual({});
    expect([...current.hidden].sort()).toEqual(["automate", "sign"]);
  });
});
