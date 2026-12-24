import {
  createElement,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
} from "react";
import type { TFunction } from "i18next";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router-dom";

import { useAuth } from "@editor/auth/UseSession";
import { useToolWorkflow } from "@editor/contexts/ToolWorkflowContext";
import { useNavigationActions } from "@editor/contexts/NavigationContext";
import { ViewerContext } from "@editor/contexts/ViewerContext";
import { useAppConfig } from "@editor/contexts/AppConfigContext";
import { useFileActions } from "@editor/contexts/file/fileHooks";
import { fileStorage } from "@editor/services/fileStorage";
import { FileDocIcon } from "@editor/components/shared/FileDocIcon";
import { getFileDocVariant } from "@editor/components/shared/filePreview/getFileTypeIcon";
import { detectFileExtension } from "@editor/utils/fileUtils";
import { openExternalUrl } from "@editor/utils/safeNavigation";
import {
  rankByFuzzy,
  idToWords,
  FUZZY_MIN_SCORE,
} from "@editor/utils/fuzzySearch";
import type { StirlingFileStub } from "@editor/types/fileContext";
import type { FileId } from "@editor/types/file";
import type { ToolId } from "@editor/types/toolId";
import {
  isComingSoonTool,
  type ToolRegistry,
} from "@editor/data/toolsTaxonomy";
import { SETTINGS_SEARCH_INDEX } from "@editor/data/settingsSearchIndex";
import { SETTINGS_SECTION_REGISTRY } from "@editor/data/settingsSectionRegistry";
import {
  buildMatchSnippet,
  findSettingsContentMatch,
} from "@editor/data/settingsContentSearch";
import {
  ACCESSIBILITY_SEARCH_INDEX,
  type AccessibilitySearchAction,
} from "@editor/data/accessibilitySearchIndex";
import { reportFocus } from "@editor/hooks/tools/checkAccessibility/reportFocus";
import {
  useEditOrReview,
  useCanOpenReview,
} from "@editor/tools/pdfTextEditor/hooks/useEditOrReview";
import type {
  SuperSearchGates,
  SuperSearchGroup,
  SuperSearchGroupId,
  SuperSearchQueryOptions,
  SuperSearchResult,
  SuperSearchScope,
  UseSuperSearchResult,
} from "@editor/types/superSearch";

// Re-exported so existing consumers keep one import site.
export type {
  SuperSearchGates,
  SuperSearchGroup,
  SuperSearchGroupId,
  SuperSearchQueryOptions,
  SuperSearchResult,
  SuperSearchScope,
  UseSuperSearchResult,
};

/**
 * How many results a ranker computes per group. This is the ceiling the
 * dropdown can reveal via "show more" — the component shows a small initial
 * slice per group and expands to the rest on demand.
 */
export const GROUP_RESULT_CEILING = 24;
/** Group display order in the dropdown. */
const GROUP_ORDER: SuperSearchGroupId[] = ["files", "tools", "settings"];

/** The editor's visibility gates, from app config + the session's flags. */
export function useSuperSearchGates(): SuperSearchGates | null {
  const { isAdmin } = useAuth();
  const { config } = useAppConfig();
  return useMemo(
    () =>
      config
        ? {
            isAdmin: isAdmin ?? config.isAdmin ?? false,
            loginEnabled: config.enableLogin ?? false,
          }
        : null,
    [isAdmin, config],
  );
}

/** The editor bar's filter chips — one per source lane. */
export function useEditorSearchScopes(): SuperSearchScope[] {
  const { t } = useTranslation();
  return useMemo(
    () => [
      {
        id: "files",
        label: t("superSearch.group.files", "Files"),
        aliases: ["file", "files"],
      },
      {
        id: "tools",
        label: t("superSearch.group.tools", "Tools"),
        aliases: ["tool", "tools"],
      },
      {
        id: "settings",
        label: t("superSearch.group.settings", "Settings"),
        aliases: ["setting", "settings"],
      },
    ],
    [t],
  );
}

/**
 * Shared scope handling for hosts that accept SuperSearchQueryOptions:
 * which source lanes are enabled for the current chip/prefix selection.
 */
export function useSearchScopeFilter(options?: SuperSearchQueryOptions): {
  scopeEnabled: (scopeId: string) => boolean;
} {
  const scopedIds = useMemo(
    () => new Set(options?.scopeIds ?? []),
    [options?.scopeIds],
  );
  const hasScopedSearch = scopedIds.size > 0;
  const scopeEnabled = useCallback(
    (scopeId: string) => !hasScopedSearch || scopedIds.has(scopeId),
    [hasScopedSearch, scopedIds],
  );
  return { scopeEnabled };
}

/** Loads the My Files stubs whenever the search surface is open. */
export function useMyFilesStubs(active: boolean): {
  stubs: StirlingFileStub[];
  loadingFiles: boolean;
} {
  const [stubs, setStubs] = useState<StirlingFileStub[]>([]);
  const [loadingFiles, setLoadingFiles] = useState(false);
  const loadedOnceRef = useRef(false);

  useEffect(() => {
    if (!active) return;
    // Refresh whenever the surface opens so newly added files appear.
    let cancelled = false;
    if (!loadedOnceRef.current) setLoadingFiles(true);
    fileStorage
      .getLeafStirlingFileStubs()
      .then((all) => {
        if (cancelled) return;
        setStubs(all);
        loadedOnceRef.current = true;
      })
      .catch((err) => {
        console.error("[SuperSearch] Failed to load file stubs:", err);
      })
      .finally(() => {
        if (!cancelled) setLoadingFiles(false);
      });
    return () => {
      cancelled = true;
    };
  }, [active]);

  return { stubs, loadingFiles };
}

export function rankFileResults(
  stubs: StirlingFileStub[],
  trimmed: string,
  openFile: (stub: StirlingFileStub) => void | Promise<void>,
  limit = GROUP_RESULT_CEILING,
): SuperSearchResult[] {
  if (!trimmed) return [];
  return rankByFuzzy(stubs, trimmed, [(s) => s.name])
    .slice(0, limit)
    .map(({ item, score }) => ({
      key: `file:${item.id}`,
      group: "files",
      title: item.name,
      privateContent: true,
      // The file-type doc icon (PDF/image/doc/…) the sidebar and grid use,
      // rather than a flat generic file glyph.
      icon: createElement(FileDocIcon, {
        variant: getFileDocVariant(
          detectFileExtension(item.name.toLowerCase()),
          (item.type ?? "").toLowerCase(),
        ),
        size: "1.15rem",
      }),
      score,
      onSelect: () => openFile(item),
    }));
}

export function rankToolResults(
  registry: Partial<ToolRegistry>,
  trimmed: string,
  openTool: (id: ToolId) => void,
  limit = GROUP_RESULT_CEILING,
): SuperSearchResult[] {
  if (!trimmed) return [];
  // Coming-soon placeholders are listed in the catalogue but can't open —
  // selecting one would land on the "tool not found" panel. Tools kept out of
  // the tool list have nothing usable to open either.
  const entries = (
    Object.entries(registry) as [ToolId, ToolRegistry[ToolId] | undefined][]
  ).filter(
    ([id, tool]) =>
      tool && !tool.hiddenFromToolList && !isComingSoonTool(id, tool),
  );
  return rankByFuzzy(entries, trimmed, [
    ([id]) => idToWords(id),
    ([, v]) => v?.name ?? "",
    ([, v]) => v?.description ?? "",
    ([, v]) => v?.synonyms ?? [],
  ])
    .slice(0, limit)
    .map(({ item: [id, tool], score }) => ({
      key: `tool:${id}`,
      group: "tools",
      title: tool?.name ?? id,
      subtitle: tool?.description,
      icon: tool?.icon,
      score,
      onSelect: () => openTool(id),
    }));
}

export function rankSettingsResults(
  trimmed: string,
  t: TFunction,
  gates: SuperSearchGates | null,
  openSettings: (section: string, anchor?: string) => void,
  limit = GROUP_RESULT_CEILING,
): SuperSearchResult[] {
  if (!trimmed) return [];

  // Sections gated like the settings nav. Null gates (config still loading)
  // hide every gated section. requiresLogin keys off the server's login mode:
  // with login on, a signed-out visitor never reaches this code.
  const visibleSections = SETTINGS_SECTION_REGISTRY.filter(
    (s) =>
      !(s.requiresLogin && !gates?.loginEnabled) &&
      !(s.adminArea && !gates?.isAdmin),
  );
  // Row context: the display label of the section the row lives in.
  const sectionLabelFor = new Map(
    visibleSections.map((s) => [s.key, t(s.labelKey, s.labelFallback)]),
  );

  // Row-level entries (deep-link by slug) take priority. Rows for
  // sections this build/user can't open are dropped with them.
  const rowMatches = rankByFuzzy(
    SETTINGS_SEARCH_INDEX.filter((e) => sectionLabelFor.has(e.section)),
    trimmed,
    [
      (e) => t(e.labelKey, e.labelFallback),
      (e) => e.labelFallback,
      (e) => e.keywords?.join(" ") ?? "",
    ],
  );
  const rows: SuperSearchResult[] = rowMatches.map(({ item, score }) => ({
    key: `setting:${item.section}:${item.anchor}`,
    group: "settings",
    title: t(item.labelKey, item.labelFallback),
    subtitle: sectionLabelFor.get(item.section),
    iconName: "settings",
    score: score + 1, // nudge rows above bare section matches
    onSelect: () => openSettings(item.section, item.anchor),
  }));
  // The nav group a section lives under, shown as result context (joined to a
  // content-match snippet with " · ").
  const groupTitle = (s: (typeof SETTINGS_SECTION_REGISTRY)[number]) =>
    s.groupLabelKey
      ? t(s.groupLabelKey, s.groupLabelFallback ?? "")
      : undefined;

  const sectionMatches = rankByFuzzy(visibleSections, trimmed, [
    (s) => t(s.labelKey, s.labelFallback),
    (s) => s.labelFallback,
    (s) => s.keywords?.join(" ") ?? "",
  ]);
  const sections: SuperSearchResult[] = sectionMatches.map(
    ({ item, score }) => ({
      key: `setting-section:${item.key}`,
      group: "settings",
      title: t(item.labelKey, item.labelFallback),
      subtitle: groupTitle(item),
      iconName: "settings",
      score,
      onSelect: () => openSettings(item.key),
    }),
  );

  // Content matches: sections whose rendered copy contains the query, so terms
  // with no curated keyword ("SMTP", a field label) still find their section.
  // Ranked below every label/keyword match; 3+ chars so a single letter doesn't
  // match half the modal. Sections already surfaced by a label match — their
  // own or a row's — are skipped so the same hit isn't listed twice.
  const labelMatchedKeys = new Set<string>([
    ...sectionMatches.map(({ item }) => item.key),
    ...rowMatches.map(({ item }) => item.section),
  ]);
  const contentMatches: SuperSearchResult[] =
    trimmed.length < 3
      ? []
      : visibleSections
          .filter((s) => !labelMatchedKeys.has(s.key))
          .flatMap((s) => {
            const match = findSettingsContentMatch(s.key, trimmed, t);
            if (!match) return [];
            const snippet = buildMatchSnippet(match, trimmed);
            const group = groupTitle(s);
            return [
              {
                key: `setting-content:${s.key}`,
                group: "settings",
                title: t(s.labelKey, s.labelFallback),
                subtitle: group ? `${group} · ${snippet}` : snippet,
                iconName: "settings",
                // Always below the weakest possible label/keyword match.
                score: FUZZY_MIN_SCORE - 10,
                onSelect: () => openSettings(s.key),
              },
            ];
          });

  return [...rows, ...sections, ...contentMatches]
    .sort((a, b) => b.score - a.score)
    .slice(0, limit);
}

export function rankAccessibilityResults(
  trimmed: string,
  t: TFunction,
  openAccessibility: (action: AccessibilitySearchAction) => void,
  limit = GROUP_RESULT_CEILING,
): SuperSearchResult[] {
  if (!trimmed) return [];
  const toolName = t("home.checkAccessibility.title", "PDF accessibility");
  return rankByFuzzy(ACCESSIBILITY_SEARCH_INDEX, trimmed, [
    (e) => t(e.labelKey, e.labelFallback),
    (e) => e.labelFallback,
    (e) => e.keywords,
  ])
    .slice(0, limit)
    .map(({ item, score }) => ({
      key: `accessibility:${item.id}`,
      group: "tools",
      title: t(item.labelKey, item.labelFallback),
      subtitle: toolName,
      iconName: item.iconName,
      score,
      onSelect: () => openAccessibility(item.opens),
    }));
}

/**
 * Orders the sources into the shared group layout, dropping empties.
 */
export function assembleSuperSearchGroups(
  byId: Partial<Record<SuperSearchGroupId, SuperSearchResult[]>>,
  t: TFunction,
  order: SuperSearchGroupId[] = GROUP_ORDER,
): SuperSearchGroup[] {
  const labels: Record<SuperSearchGroupId, string> = {
    files: t("superSearch.group.files", "Files"),
    tools: t("superSearch.group.tools", "Tools"),
    settings: t("superSearch.group.settings", "Settings"),
  };
  return order
    .map((id) => ({
      id,
      label: labels[id],
      results: byId[id] ?? [],
    }))
    .filter((g) => g.results.length > 0);
}

/**
 * The editor's results provider: the shared sources wired to in-app select
 * actions (open file → viewer, select tool in the workbench, deep-link into
 * the settings page).
 *
 * @param query   current search text
 * @param active  whether the search surface is open; gates the My Files load
 */
export function useSuperSearch(
  query: string,
  active: boolean,
  options?: SuperSearchQueryOptions,
): UseSuperSearchResult {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const {
    toolRegistry,
    handleToolSelect,
    handleToolSelectForced,
    toolAvailability,
  } = useToolWorkflow();
  const { actions: navActions } = useNavigationActions();
  const { actions: fileActions } = useFileActions();
  // ViewerContext is only present once the viewer subtree mounts; treat as
  // optional. Read through a ref: the provider value is rebuilt every viewer
  // render, and a direct dependency would re-rank every result lane on each
  // page turn — openFile only needs the value at click time.
  const viewer = useContext(ViewerContext);
  const viewerRef = useRef(viewer);
  useEffect(() => {
    viewerRef.current = viewer;
  }, [viewer]);

  const trimmed = query.trim();
  const { stubs, loadingFiles } = useMyFilesStubs(active);
  const { scopeEnabled } = useSearchScopeFilter(options);

  // --- Actions -----------------------------------------------------------
  const openFile = useCallback(
    async (stub: StirlingFileStub) => {
      try {
        // The file already lives in storage — load it as a stub so its id and
        // metadata are preserved (addFiles would persist a duplicate record).
        await fileActions.addStirlingFileStubs([stub], { selectFiles: true });
        // Leaving the library is the view changing; HomePage takes the path with it.
        navActions.setWorkbench("viewer");
        viewerRef.current?.setActiveFileId?.(stub.id);
      } catch (err) {
        console.error("[SuperSearch] Failed to open file:", stub.name, err);
      }
    },
    [fileActions, navActions],
  );

  const openTool = useCallback(
    (id: ToolId) => {
      // Link tools have no in-editor UI — selecting one shows a "tool not
      // found" panel. Open their destination directly, matching how the
      // editor's tool lists treat them.
      const link = toolRegistry[id]?.link;
      if (link) {
        openExternalUrl(link);
        return;
      }
      // Tools whose backend endpoint isn't served in this environment are
      // flagged unavailable; handleToolSelect silently no-ops them. For a
      // search ("take me to Repair") we still want the click to open the
      // tool's UI, so fall back to the forced path for those. Available tools
      // keep the normal path so the unsaved-changes guard still applies.
      const available = toolAvailability[id]?.available !== false;
      if (available) {
        handleToolSelect(id);
      } else {
        handleToolSelectForced(id);
      }
    },
    [handleToolSelect, handleToolSelectForced, toolAvailability, toolRegistry],
  );

  const openSettings = useCallback(
    (section: string, anchor?: string) => {
      const path = anchor
        ? `/settings/${section}#${encodeURIComponent(anchor)}`
        : `/settings/${section}`;
      navigate(path);
    },
    [navigate],
  );

  const { startReview } = useEditOrReview();
  const openAccessibility = useCallback(
    (action: AccessibilitySearchAction) => {
      const activeFileId = viewerRef.current?.activeFileId;
      // With no file to review, the tool asks for one.
      if (!activeFileId) {
        openTool("checkAccessibility");
        return;
      }
      const fileId = activeFileId as FileId;
      if (action.kind === "report") {
        reportFocus.set({ fileId, control: action.control });
        openTool("checkAccessibility");
        return;
      }
      startReview({
        fileId,
        pageIndex: 0,
        target: action.start,
        autoTag: action.autoTag,
      });
    },
    [openTool, startReview],
  );
  const accessibilityAvailable = useCanOpenReview();

  // --- Assemble ----------------------------------------------------------
  const gates = useSuperSearchGates();

  const groups = useMemo<SuperSearchGroup[]>(() => {
    const assembledGroups = assembleSuperSearchGroups(
      {
        files: scopeEnabled("files")
          ? rankFileResults(stubs, trimmed, openFile)
          : [],
        tools: scopeEnabled("tools")
          ? [
              ...rankToolResults(toolRegistry, trimmed, openTool),
              ...(accessibilityAvailable
                ? rankAccessibilityResults(trimmed, t, openAccessibility)
                : []),
            ]
              .sort((a, b) => b.score - a.score)
              .slice(0, GROUP_RESULT_CEILING)
          : [],
        settings: scopeEnabled("settings")
          ? rankSettingsResults(trimmed, t, gates, openSettings)
          : [],
      },
      t,
    );

    return assembledGroups.map((group) => ({
      ...group,
      sectionLabel:
        group.id === "settings"
          ? t("superSearch.group.settings", "Settings")
          : t("portal.nav.editor", "Editor"),
    }));
  }, [
    stubs,
    trimmed,
    openFile,
    toolRegistry,
    openTool,
    accessibilityAvailable,
    openAccessibility,
    gates,
    openSettings,
    scopeEnabled,
    t,
  ]);

  const flatResults = useMemo(() => groups.flatMap((g) => g.results), [groups]);

  return { groups, flatResults, loadingFiles };
}
