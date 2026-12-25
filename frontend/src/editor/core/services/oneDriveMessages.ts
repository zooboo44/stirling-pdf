import type { TFunction } from "i18next";
import type {
  OneDriveFailure,
  OneDrivePickOptions,
} from "@editor/services/oneDrivePickerService";

export function oneDriveFailureMessage(
  t: TFunction,
  failure: OneDriveFailure,
): string {
  return failure === "popupBlocked"
    ? t(
        "provider.onedrive.errors.popupBlocked",
        "Your browser blocked the Microsoft sign-in window. Allow pop-ups for this site and try again.",
      )
    : t(
        "provider.onedrive.errors.unreachable",
        "Couldn't reach OneDrive. Check your connection and try again.",
      );
}

export function oneDrivePickerLabels(
  t: TFunction,
  title: string,
): NonNullable<OneDrivePickOptions["labels"]> {
  return {
    title,
    close: t("close", "Close"),
    loading: t("provider.onedrive.pickerLoading", "Connecting to OneDrive..."),
  };
}
