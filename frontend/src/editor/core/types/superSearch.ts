import type React from "react";
import type { IconName } from "@editor/ui/Icon";

/**
 * The super search's shared contract: what a results provider returns and the
 * shapes hosts exchange with the shared rankers.
 */

export type SuperSearchGroupId = "files" | "tools" | "settings";

export interface SuperSearchResult {
  /** Stable unique key across all groups. */
  key: string;
  /** The id of the group it belongs to. */
  group: string;
  title: string;
  subtitle?: string;
  /** Set when the title or subtitle is user content, such as a file name or an
   * email, to keep it out of analytics and feedback captures. */
  privateContent?: boolean;
  /** Registry icon name (files/settings); tools provide a node via `icon`. */
  iconName?: IconName;
  icon?: React.ReactNode;
  score: number;
  onSelect: () => void | Promise<void>;
}

export interface SuperSearchGroup {
  id: string;
  label: string;
  /** Optional higher-level section label rendered above consecutive groups. */
  sectionLabel?: string;
  results: SuperSearchResult[];
}

export interface SuperSearchScope {
  id: string;
  label: string;
  aliases?: string[];
}

export interface UseSuperSearchResult {
  /** Non-empty groups, in display order. */
  groups: SuperSearchGroup[];
  /** All results flattened in display order (for keyboard navigation). */
  flatResults: SuperSearchResult[];
  /** True while the My Files store is loading for the first time. */
  loadingFiles: boolean;
}

export interface SuperSearchQueryOptions {
  scopeIds?: readonly string[];
}

/**
 * Visibility gates of the settings source. Hosts pass
 * `null` while the app config is still loading — the rankers treat that as
 * "most restrictive" so gated results can appear once config lands but never
 * flash open before it.
 */
export interface SuperSearchGates {
  isAdmin: boolean;
  loginEnabled: boolean;
}
