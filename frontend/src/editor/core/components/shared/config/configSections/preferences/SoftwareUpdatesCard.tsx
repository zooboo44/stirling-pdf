import { useEffect, useState } from "react";
import { Icon } from "@editor/ui/Icon";
import { Badge, Group, Paper, Stack, Text } from "@mantine/core";
import { useTranslation } from "react-i18next";
import { Button } from "@editor/ui/Button";
import { useAppConfig } from "@editor/contexts/AppConfigContext";
import UpdateModal from "@editor/components/shared/UpdateModal";
import { updateService, UpdateSummary } from "@editor/services/updateService";

/**
 * Version information and the update check. The page decides whether this card
 * exists at all, so mounting it is what arms the on-open check.
 */
export function SoftwareUpdatesCard() {
  const { t } = useTranslation();
  const { config } = useAppConfig();
  const [updateSummary, setUpdateSummary] = useState<UpdateSummary | null>(
    null,
  );
  const [updateModalOpened, setUpdateModalOpened] = useState(false);
  const [checkingUpdate, setCheckingUpdate] = useState(false);
  const currentVersion = config?.appVersion ?? null;

  useEffect(() => {
    if (currentVersion) {
      checkForUpdate();
    }
  }, [currentVersion, config?.machineType]);

  const checkForUpdate = async () => {
    if (!currentVersion) return;

    setCheckingUpdate(true);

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
      updateService.compareVersions(summary.latest_version, currentVersion) > 0
    ) {
      setUpdateSummary(summary);
    } else {
      setUpdateSummary(null);
    }

    setCheckingUpdate(false);
  };

  return (
    <>
      <Paper withBorder p="md" radius="md">
        <Stack gap="md">
          <Group justify="space-between" align="center">
            <Text size="xs" c="dimmed">
              {t(
                "settings.general.updates.description",
                "Check for updates and view version information",
              )}
            </Text>
            {updateSummary && (
              <Badge
                color={updateSummary.max_priority === "urgent" ? "red" : "blue"}
                variant="filled"
              >
                {updateSummary.max_priority === "urgent"
                  ? t("update.urgentUpdateAvailable", "Urgent Update")
                  : t("update.updateAvailable", "Update Available")}
              </Badge>
            )}
          </Group>
          <Group justify="space-between" align="center">
            <div>
              {currentVersion && (
                <Text size="sm" c="dimmed">
                  {t(
                    "settings.general.updates.currentBackendVersion",
                    "Current Backend Version",
                  )}
                  :{" "}
                  <Text component="span" fw={500}>
                    {currentVersion}
                  </Text>
                </Text>
              )}
              {updateSummary && (
                <Text size="sm" c="dimmed" mt={4}>
                  {t(
                    "settings.general.updates.latestVersion",
                    "Latest Version",
                  )}
                  :{" "}
                  <Text component="span" fw={500} c="var(--c-accent-text)">
                    {updateSummary.latest_version}
                  </Text>
                </Text>
              )}
            </div>
            <Group gap="sm">
              <Button
                size="sm"
                variant="secondary"
                onClick={checkForUpdate}
                loading={checkingUpdate}
                disabled={!currentVersion}
                leftSection={<Icon name="refresh-cw" size="1rem" />}
              >
                {t(
                  "settings.general.updates.checkForUpdates",
                  "Check for Updates",
                )}
              </Button>
              {updateSummary && (
                <Button
                  size="sm"
                  accent={
                    updateSummary.max_priority === "urgent"
                      ? "danger"
                      : "default"
                  }
                  onClick={() => setUpdateModalOpened(true)}
                  leftSection={<Icon name="square-arrow-down" size="1rem" />}
                >
                  {t("settings.general.updates.viewDetails", "View Details")}
                </Button>
              )}
            </Group>
          </Group>
        </Stack>
      </Paper>

      {/* Update Modal */}
      {updateSummary && (
        <UpdateModal
          opened={updateModalOpened}
          onClose={() => setUpdateModalOpened(false)}
          onRemindLater={() => {
            localStorage.setItem(
              "stirling-pdf-updater:snoozedUntil",
              String(Date.now() + 24 * 60 * 60 * 1000),
            );
          }}
          currentVersion={currentVersion ?? ""}
          updateSummary={updateSummary}
          machineInfo={{
            machineType: config?.machineType ?? "unknown",
            activeSecurity: config?.activeSecurity ?? false,
            licenseType: config?.license ?? "NORMAL",
          }}
        />
      )}
    </>
  );
}
