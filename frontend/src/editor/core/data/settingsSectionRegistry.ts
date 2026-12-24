import { NavKey } from "@editor/components/shared/config/types";

/**
 * A whole settings section (nav tab), described as pure data so the global
 * super search can offer section-level results.
 *
 * This is the single source of truth for *which settings sections are
 * searchable*. It is intentionally **component-free**: the
 * always-mounted top bar imports it (via `@editor/data/settingsSectionRegistry`)
 * to feed the super search, and pulling the heavy settings component tree in
 * here would defeat the lazy-loaded settings page.
 *
 * A section only belongs here if the settings nav can render it - otherwise
 * search would deep-link to a tab that doesn't exist.
 *
 * Per-user visibility (admin / login) is expressed by the flags below and
 * applied by the super search at query time, mirroring the nav's own gating.
 */
export interface SettingsSectionEntry {
  /** Nav key; used for the `/settings/{key}` deep link. */
  key: NavKey;
  /** i18n key for the display label. */
  labelKey: string;
  /** English fallback / default for the label. */
  labelFallback: string;
  /**
   * The nav group this section sits under ("Preferences",
   * "Configuration", …) — shown as result context ("Group · match").
   * Same keys the nav builder uses.
   */
  groupLabelKey?: string;
  groupLabelFallback?: string;
  /** Extra English terms to match against (synonyms, related words). */
  keywords?: string[];
  /** Surface only when login mode is on (e.g. account, API keys). */
  requiresLogin?: boolean;
  /** Administrators only. */
  adminArea?: boolean;
}

/** The account sections exist only while sign-in is on. */
export const SETTINGS_SECTION_REGISTRY: SettingsSectionEntry[] = [
  {
    key: "general",
    labelKey: "settings.general.title",
    labelFallback: "General",
    keywords: [
      "theme",
      "language",
      "appearance",
      "preferences",
      "startup",
      "hotkey",
      "shortcut",
      "keybinding",
      "keyboard",
    ],
    groupLabelKey: "settings.preferences.title",
    groupLabelFallback: "Preferences",
  },
  {
    key: "account",
    labelKey: "accounts.nav.mine",
    labelFallback: "My account",
    keywords: ["profile", "email", "password", "api key", "sign out"],
    groupLabelKey: "accounts.nav.own",
    groupLabelFallback: "You",
    requiresLogin: true,
  },
  {
    key: "spaces",
    labelKey: "accounts.nav.spaces",
    labelFallback: "Spaces",
    keywords: ["shared files", "members", "upload", "folder"],
    groupLabelKey: "accounts.nav.own",
    groupLabelFallback: "You",
    requiresLogin: true,
  },
  {
    key: "people",
    labelKey: "accounts.nav.people",
    labelFallback: "People",
    keywords: ["users", "accounts", "roles", "administrator", "reset password"],
    groupLabelKey: "accounts.nav.server",
    groupLabelFallback: "This server",
    requiresLogin: true,
    adminArea: true,
  },
  {
    key: "audit",
    labelKey: "accounts.nav.audit",
    labelFallback: "Audit log",
    keywords: ["events", "history", "activity", "csv"],
    groupLabelKey: "accounts.nav.server",
    groupLabelFallback: "This server",
    requiresLogin: true,
    adminArea: true,
  },
  {
    key: "about",
    labelKey: "settings.about.title",
    labelFallback: "About",
    keywords: [
      "about",
      "tours",
      "walkthrough",
      "legal",
      "terms",
      "privacy",
      "cookie",
      "licence",
      "license",
      "attribution",
      "dependencies",
    ],
    groupLabelKey: "settings.about.title",
    groupLabelFallback: "About",
  },
];
