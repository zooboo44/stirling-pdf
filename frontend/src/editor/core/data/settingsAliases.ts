import type { NavKey } from "@editor/components/shared/config/types";

/**
 * Retired section keys and the section that now holds their content, so a
 * bookmark or search result for a folded row still lands on the right page
 * instead of falling through to whichever row happens to be first.
 *
 * `account` is a page of its own while somebody is signed in, which wins over
 * the alias.
 */
export const BASE_SECTION_ALIASES: Partial<Record<string, NavKey>> = {
  help: "about",
  legal: "about",
  backendThirdPartyLicenses: "about",
  frontendThirdPartyLicenses: "about",
  hotkeys: "general",
  account: "general",
};
