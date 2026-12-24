import { useTranslation } from "react-i18next";
import { SettingsCard } from "@editor/components/shared/config/SettingsCard";
import { useAppConfig } from "@editor/contexts/AppConfigContext";
import { AdminSetupBanner } from "@editor/components/shared/config/configSections/preferences/AdminSetupBanner";
import { AppearanceCard } from "@editor/components/shared/config/configSections/preferences/AppearanceCard";
import { EditorDefaultsCard } from "@editor/components/shared/config/configSections/preferences/EditorDefaultsCard";
import { DownloadsCard } from "@editor/components/shared/config/configSections/preferences/DownloadsCard";
import { SoftwareUpdatesCard } from "@editor/components/shared/config/configSections/preferences/SoftwareUpdatesCard";
import { HotkeysCard } from "@editor/components/shared/config/configSections/preferences/HotkeysCard";
import "@editor/components/shared/config/configSections/preferences/PreferencesSection.css";

/** True when the URL deep-links at the shortcuts card, which starts collapsed. */
function focusIsHotkeys(): boolean {
  const anchor = window.location.hash.replace(/^#/, "");
  return anchor === "hotkeys" || anchor.startsWith("setting-hotkeys");
}

/**
 * Everything you set for yourself. Every control writes as you touch it, so the
 * page has no draft and no save footer.
 *
 * Shortcuts stays last and collapsed: it renders a row per registered tool and
 * would otherwise bury everything above it.
 */
export default function PreferencesSection() {
  const { t } = useTranslation();
  const { config } = useAppConfig();
  const startHotkeysOpen = focusIsHotkeys();

  // Not mounting the card is what skips the update check.
  const showUpdates = Boolean(config?.appVersion);

  return (
    <div className="settings-section-container">
      <div className="preferences-section">
        <AdminSetupBanner />

        <SettingsCard
          id="appearance"
          title={t("settings.preferences.appearance", "Appearance")}
        >
          <AppearanceCard />
        </SettingsCard>

        <SettingsCard
          id="editorDefaults"
          title={t("settings.preferences.editorDefaults", "Editor defaults")}
        >
          <EditorDefaultsCard />
        </SettingsCard>

        <SettingsCard
          id="downloads"
          title={t("settings.preferences.downloads", "Downloads")}
        >
          <DownloadsCard />
        </SettingsCard>

        {showUpdates && (
          <SettingsCard
            id="softwareUpdates"
            title={t("settings.general.updates.title", "Software Updates")}
          >
            <SoftwareUpdatesCard />
          </SettingsCard>
        )}

        <SettingsCard
          id="hotkeys"
          title={t("settings.hotkeys.title", "Keyboard Shortcuts")}
          description={t(
            "settings.hotkeys.description",
            'Customize keyboard shortcuts for quick tool access. Click "Change shortcut" and press a new key combination. Press Esc to cancel.',
          )}
          // A row per registered tool, so it stays shut and unmounted until asked for.
          defaultCollapsed={!startHotkeysOpen}
          lazy
        >
          <HotkeysCard />
        </SettingsCard>
      </div>
    </div>
  );
}
