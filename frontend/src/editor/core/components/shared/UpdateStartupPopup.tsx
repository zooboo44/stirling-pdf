import { useEffect, useRef, useState } from "react";
import { useAppConfig } from "@editor/contexts/AppConfigContext";
import { useIsMobile } from "@editor/hooks/useIsMobile";
import {
  updateService,
  type UpdateSummary,
} from "@editor/services/updateService";
import { isUpdatePopupAllowed } from "@editor/components/shared/updatePopupGate";
import UpdateModal from "@editor/components/shared/UpdateModal";

/** Keeps the check from racing the initial config load and sign-in on slow networks. */
const STARTUP_DELAY_MS = 15_000;

/** localStorage key used by the "Remind me later" button on the UpdateModal. */
const SNOOZE_KEY = "stirling-pdf-updater:snoozedUntil";
const SNOOZE_DURATION_MS = 24 * 60 * 60 * 1000;

/** Shows the UpdateModal on startup when a newer Stirling-PDF version is available. */
export function UpdateStartupPopup() {
  const { config } = useAppConfig();
  const isMobile = useIsMobile();

  const currentVersion = config?.appVersion ?? null;

  const [updateSummary, setUpdateSummary] = useState<UpdateSummary | null>(
    null,
  );
  const [showModal, setShowModal] = useState(false);
  const hasChecked = useRef(false);

  const allowed = isUpdatePopupAllowed(config, isMobile);

  useEffect(() => {
    if (hasChecked.current) return;
    if (!currentVersion) return;
    if (!allowed) return;
    hasChecked.current = true;

    const timer = setTimeout(async () => {
      // Respect the 24h snooze set by the "Remind me later" button.
      const snoozedUntil = localStorage.getItem(SNOOZE_KEY);
      if (snoozedUntil && Date.now() < parseInt(snoozedUntil, 10)) return;

      try {
        const machineInfo = {
          machineType: config?.machineType ?? "unknown",
          activeSecurity: config?.activeSecurity ?? false,
          licenseType: config?.license ?? "NORMAL",
        };
        const summary = await updateService.getUpdateSummary(
          currentVersion,
          machineInfo,
        );
        if (
          summary?.latest_version &&
          updateService.compareVersions(
            summary.latest_version,
            currentVersion,
          ) > 0
        ) {
          setUpdateSummary(summary);
          setShowModal(true);
        }
      } catch (err) {
        // Surface as a console warning — a silent failure here is preferable
        // to a noisy error banner on every offline startup.
        console.warn("[UpdateStartupPopup] startup update check failed:", err);
      }
    }, STARTUP_DELAY_MS);

    return () => clearTimeout(timer);
  }, [
    allowed,
    currentVersion,
    config?.machineType,
    config?.activeSecurity,
    config?.license,
  ]);

  if (!allowed) return null;
  if (!updateSummary || !currentVersion) return null;

  const machineInfo = {
    machineType: config?.machineType ?? "unknown",
    activeSecurity: config?.activeSecurity ?? false,
    licenseType: config?.license ?? "NORMAL",
  };

  return (
    <UpdateModal
      opened={showModal}
      onClose={() => setShowModal(false)}
      onRemindLater={() => {
        localStorage.setItem(
          SNOOZE_KEY,
          String(Date.now() + SNOOZE_DURATION_MS),
        );
        setShowModal(false);
      }}
      currentVersion={currentVersion}
      updateSummary={updateSummary}
      machineInfo={machineInfo}
    />
  );
}

export default UpdateStartupPopup;
