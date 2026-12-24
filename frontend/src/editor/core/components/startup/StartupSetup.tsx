import { useState, type ReactNode } from "react";
import { AnalyticsPrompt } from "@editor/components/startup/AnalyticsPrompt";
import { useAuth } from "@editor/auth/UseSession";
import { useAppConfig } from "@editor/contexts/AppConfigContext";
import apiClient from "@editor/services/apiClient";

/** Holds the app back until an admin has answered the server's open analytics question. */
export function StartupSetup({ children }: { children: ReactNode }) {
  const { config, refetch } = useAppConfig();
  const { isAdmin } = useAuth();
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [answered, setAnswered] = useState(false);

  const handleChoice = async (enabled: boolean) => {
    if (saving) return;
    setSaving(true);
    setError(null);
    const formData = new FormData();
    formData.append("enabled", String(enabled));
    try {
      await apiClient.post(
        "/api/v1/settings/update-enable-analytics",
        formData,
      );
      await refetch();
      setAnswered(true);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : String(cause));
    } finally {
      setSaving(false);
    }
  };

  // Without sign-in nobody is known to be the admin, so nobody is asked.
  const canAnswer =
    config?.enableLogin !== false && (isAdmin ?? Boolean(config?.isAdmin));

  if (!answered && canAnswer && config?.enableAnalytics == null) {
    return (
      <AnalyticsPrompt
        error={error}
        onChoose={(enabled) => void handleChoice(enabled)}
      />
    );
  }

  return <>{children}</>;
}
