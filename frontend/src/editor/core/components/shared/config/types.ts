import type React from "react";
import type { IconName } from "@editor/ui/Icon";

export type NavKey =
  | "general"
  | "account"
  | "spaces"
  | "people"
  | "audit"
  | "about"
  | "feedback";

// Nav structure of the settings page. Lives here (not configNavSections) so
// consumers that only need the shape don't pull the whole section-component
// tree into their build's typecheck graph.
export interface ConfigNavItem {
  key: NavKey;
  label: string;
  /** One line under the page title. The page owns the header; sections don't repeat it. */
  description?: string;
  icon: IconName;
  component: React.ReactNode;
}

export interface ConfigNavSection {
  /** Stable across languages. */
  id?: string;
  title: string;
  items: ConfigNavItem[];
}
