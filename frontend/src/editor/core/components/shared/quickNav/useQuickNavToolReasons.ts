import { useEffect, useMemo, useState } from "react";
import { useTranslation } from "react-i18next";
import { useMultipleEndpointsEnabled } from "@editor/hooks/useEndpointConfig";
import { usePreferences } from "@editor/contexts/PreferencesContext";
import { getDisabledLabel } from "@editor/components/tools/fullscreen/shared";
import type { QuickNavToolReasons } from "@editor/contexts/QuickNavHostContext";
import type { ToolId } from "@editor/types/toolId";

const ENTRY_ENDPOINTS = {
  automate: ["automate"],
  sign: ["sign"],
  certSign: ["cert-sign"],
} satisfies Partial<Record<ToolId, string[]>>;

// Object.keys widens to string, which a tool-id-keyed record can't be indexed by.
const ENDPOINT_ENTRIES = Object.keys(
  ENTRY_ENDPOINTS,
) as (keyof typeof ENTRY_ENDPOINTS)[];

type Cause = "missingDependency" | "disabledByAdmin";
type Causes = Partial<Record<ToolId, Cause>>;
const CAUSES: Cause[] = ["missingDependency", "disabledByAdmin"];
const NO_HIDDEN: ToolId[] = [];

/** Causes, not sentences, so a language change can't resurrect stale text. */
const STORAGE_KEY = "stirling.quickNav.toolCauses";

function readRemembered(): Causes | null {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const parsed: unknown = JSON.parse(raw);
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
      return null;
    }
    const known = Object.entries(parsed as Record<string, unknown>).filter(
      ([, cause]) => CAUSES.includes(cause as Cause),
    ) as [ToolId, Cause][];
    return Object.fromEntries(known);
  } catch {
    return null;
  }
}

function remember(causes: Causes): void {
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(causes));
  } catch {
    // Won't survive the next reload.
  }
}

function causesFor(
  endpointStatus: Record<string, boolean>,
  endpointDetails: Record<string, { reason?: string | null }>,
): Causes {
  const causes: Causes = {};
  for (const entry of ENDPOINT_ENTRIES) {
    const off = ENTRY_ENDPOINTS[entry].filter(
      (name) => endpointStatus[name] === false,
    );
    if (off.length === 0) continue;
    causes[entry] = off.some(
      (name) => endpointDetails[name]?.reason === "DEPENDENCY",
    )
      ? "missingDependency"
      : "disabledByAdmin";
  }
  return causes;
}

export interface QuickNavToolState {
  /** Why a rail entry can't be used. Null means no answer yet, an empty map nothing wrong. */
  reasons: QuickNavToolReasons | null;
  /** Unusable entries to leave off the rail; they have no reason. */
  hidden: ToolId[];
}

export function useQuickNavToolReasons(): QuickNavToolState {
  const { t } = useTranslation();
  const hideUnavailable = usePreferences().preferences.hideUnavailableTools;
  const endpoints = useMemo(() => Object.values(ENTRY_ENDPOINTS).flat(), []);
  const { endpointStatus, endpointDetails, loading } =
    useMultipleEndpointsEnabled(endpoints);

  // Read once: later reads would fight the live answer.
  const [remembered] = useState(readRemembered);

  const live = useMemo(
    // A half answer would dim entries it can't see yet.
    () => (loading ? null : causesFor(endpointStatus, endpointDetails)),
    [loading, endpointStatus, endpointDetails],
  );

  // Keyed on contents: the object is rebuilt every render.
  const liveKey = live ? JSON.stringify(live) : null;
  useEffect(() => {
    if (liveKey) remember(JSON.parse(liveKey) as Causes);
  }, [liveKey]);

  const causes = live ?? remembered;

  return useMemo(() => {
    if (!causes) return { reasons: null, hidden: NO_HIDDEN };
    const reasons: QuickNavToolReasons = {};
    const hidden: ToolId[] = [];
    for (const entry of Object.keys(causes) as ToolId[]) {
      const cause = causes[entry];
      if (!cause) continue;
      if (hideUnavailable) {
        hidden.push(entry);
        continue;
      }
      // These labels normally sit in front of a tool name, hence the trailing colon.
      const { key, fallback } = getDisabledLabel(cause);
      reasons[entry] = t(key, fallback).replace(/:\s*$/, "");
    }
    return { reasons, hidden: hidden.length > 0 ? hidden : NO_HIDDEN };
  }, [causes, hideUnavailable, t]);
}
