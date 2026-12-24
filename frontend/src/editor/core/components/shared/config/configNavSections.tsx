import { useTranslation } from "react-i18next";
import { createAccountNavSections } from "@editor/accounts/settings/accountNavSections";
import { useAuth } from "@editor/auth/UseSession";
import PreferencesSection from "@editor/components/shared/config/configSections/preferences/PreferencesSection";
import AboutSection from "@editor/components/shared/config/configSections/AboutSection";
import FeedbackSection from "@editor/components/shared/config/configSections/FeedbackSection";
import { useFeedback } from "@editor/hooks/useFeedback";
import type { ConfigNavSection } from "@editor/components/shared/config/types";

/**
 * The settings sections this server offers the signed-in user.
 *
 * @param onRequestClose closes settings - the guided tours need the page out of
 *   the way before they can run.
 */
export function useConfigNavSections(
  onRequestClose: () => void,
): ConfigNavSection[] {
  const { t } = useTranslation();
  const feedbackAvailable = useFeedback() !== null;
  const { user, isAdmin } = useAuth();

  return [
    {
      id: "preferences",
      title: t("settings.preferences.title", "Preferences"),
      items: [
        {
          key: "general",
          label: t("settings.general.title", "General"),
          description: t(
            "settings.preferences.description",
            "How the editor looks and behaves for you, and your account.",
          ),
          icon: "settings",
          component: <PreferencesSection />,
        },
      ],
    },
    ...(user ? createAccountNavSections(t, isAdmin === true) : []),
    // Reference material: read once and rarely revisited, so it is one page
    // rather than four rows you have to open in turn.
    {
      id: "about",
      title: t("settings.about.title", "About"),
      items: [
        {
          key: "about",
          label: t("settings.about.title", "About"),
          description: t(
            "settings.about.description",
            "Tours, legal documents and the licences of everything bundled with this build.",
          ),
          icon: "circle-question-mark",
          component: <AboutSection onRequestClose={onRequestClose} />,
        },
        ...(feedbackAvailable
          ? [
              {
                key: "feedback" as const,
                label: t("settings.feedback.label", "Feedback"),
                icon: "message-square" as const,
                component: <FeedbackSection />,
              },
            ]
          : []),
      ],
    },
  ];
}
