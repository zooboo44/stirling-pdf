import { useCallback, useEffect, useMemo, useState } from "react";
import { useTranslation } from "react-i18next";
import { useAppConfig } from "@editor/contexts/AppConfigContext";
import {
  acceptToExtensions,
  classifyOneDriveFailure,
  getOneDriveConfig,
  getOneDrivePickerService,
  isUserCancelled,
} from "@editor/services/oneDrivePickerService";
import {
  oneDriveFailureMessage,
  oneDrivePickerLabels,
} from "@editor/services/oneDriveMessages";

interface UseOneDrivePickerOptions {
  multiple?: boolean;
  accept?: string;
}

interface UseOneDrivePickerReturn {
  isEnabled: boolean;
  isLoading: boolean;
  error: string | null;
  clearError: () => void;
  openPicker: (options?: UseOneDrivePickerOptions) => Promise<File[]>;
}

export function useOneDrivePicker(): UseOneDrivePickerReturn {
  const { t, i18n } = useTranslation();
  const { config } = useAppConfig();
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const clearError = useCallback(() => setError(null), []);

  const oneDriveConfig = useMemo(
    () => getOneDriveConfig(config),
    [
      config?.microsoftEnabled,
      config?.microsoftClientId,
      config?.microsoftTenant,
      config?.microsoftGraphUrl,
    ],
  );
  const isEnabled = oneDriveConfig !== null;

  useEffect(() => {
    if (oneDriveConfig) {
      getOneDrivePickerService()
        .initialize(oneDriveConfig)
        .catch((err: unknown) => console.error("OneDrive init failed:", err));
    }
  }, [oneDriveConfig]);

  const openPicker = useCallback(
    async (options: UseOneDrivePickerOptions = {}): Promise<File[]> => {
      if (!oneDriveConfig) {
        setError(
          t(
            "provider.onedrive.errors.notConfigured",
            "OneDrive is not configured",
          ),
        );
        return [];
      }
      try {
        setIsLoading(true);
        setError(null);
        const service = getOneDrivePickerService();
        await service.initialize(oneDriveConfig);
        return await service.pick({
          multiple: options.multiple ?? true,
          extensions: acceptToExtensions(options.accept),
          locale: i18n?.language,
          labels: oneDrivePickerLabels(
            t,
            t("provider.onedrive.pickerTitle", "Choose files from OneDrive"),
          ),
        });
      } catch (err) {
        if (isUserCancelled(err)) return [];
        console.error("OneDrive picker error:", err);
        const failure = classifyOneDriveFailure(err);
        if (failure) {
          setError(oneDriveFailureMessage(t, failure));
        } else {
          setError(
            err instanceof Error
              ? err.message
              : t(
                  "provider.onedrive.errors.pickerFailed",
                  "Failed to open OneDrive",
                ),
          );
        }
        return [];
      } finally {
        setIsLoading(false);
      }
    },
    [oneDriveConfig, i18n?.language, t],
  );

  return useMemo(
    () => ({
      isEnabled,
      isLoading,
      error,
      clearError,
      openPicker,
    }),
    [isEnabled, isLoading, error, clearError, openPicker],
  );
}
