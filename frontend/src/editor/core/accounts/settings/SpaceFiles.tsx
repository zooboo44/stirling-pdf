import { useRef, useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import { describeError } from "@editor/accounts/api/errors";
import { spacesClient } from "@editor/accounts/api/spacesClient";
import type { Space, SpaceFile } from "@editor/accounts/api/types";
import { ConfirmDialog } from "@editor/accounts/components/ConfirmDialog";
import { ErrorNote } from "@editor/accounts/components/ErrorNote";
import { formatTime } from "@editor/accounts/components/formatTime";
import { QueryNote } from "@editor/accounts/components/QueryNote";
import { useAction } from "@editor/accounts/components/useAction";
import { SettingsEmptyState } from "@editor/components/shared/config/SettingsEmptyState";
import { qk } from "@editor/query/keys";
import { downloadBlob } from "@editor/utils/downloadUtils";
import { formatFileSize } from "@editor/utils/fileUtils";
import { type CellAction, column, DataTable } from "@editor/ui/DataTable";
import { FilePicker } from "@editor/ui/FilePicker";
import { Icon } from "@editor/ui/Icon";
import "@editor/accounts/accounts.css";

export function SpaceFiles({ space }: { space: Space }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const clearPicker = useRef<() => void>(null);
  const [deleting, setDeleting] = useState<SpaceFile | null>(null);
  const canEdit = space.role !== "VIEWER";
  const { data, error, isPending, refetch } = useQuery({
    queryKey: qk.spaceFiles(space.id),
    queryFn: () => spacesClient.listFiles(space.id),
  });
  const reload = () =>
    queryClient.invalidateQueries({ queryKey: qk.spaceFiles(space.id) });
  const transfer = useAction((failure) =>
    describeError(failure, t, {
      "413": t(
        "accounts.spaces.tooLarge",
        "That file is larger than this server accepts.",
      ),
    }),
  );

  const upload = async (files: File[]) => {
    // The same file can be picked again after a failure only once the picker is cleared.
    clearPicker.current?.();
    if (files.length === 0) return;
    await transfer.run(async () => {
      try {
        for (const file of files) await spacesClient.uploadFile(space.id, file);
      } finally {
        // Files sent before a failure are on the server, so show them either way.
        await reload();
      }
    });
  };
  const download = (file: SpaceFile) =>
    transfer.run(async () =>
      downloadBlob(
        await spacesClient.downloadFile(space.id, file.id),
        file.name,
      ),
    );

  const columns = [
    column.entity<SpaceFile>({
      key: "name",
      header: t("accounts.spaces.name", "Name"),
      primary: (file) => file.name,
      sortable: true,
      privateContent: true,
    }),
    column.number<SpaceFile>({
      key: "size",
      header: t("accounts.spaces.size", "Size"),
      get: (file) => file.size,
      format: formatFileSize,
      sortable: true,
    }),
    column.muted<SpaceFile>({
      key: "uploadedBy",
      header: t("accounts.spaces.addedBy", "Added by"),
      get: (file) => file.uploadedBy,
      privateContent: true,
    }),
    column.muted<SpaceFile>({
      key: "uploadedAt",
      header: t("accounts.spaces.added", "Added"),
      get: (file) => formatTime(file.uploadedAt),
      sortBy: (file) => file.uploadedAt ?? "",
      sortable: true,
    }),
    column.actions<SpaceFile>({
      key: "actions",
      header: t("accounts.actions.column", "Actions"),
      get: (file) => {
        const actions: CellAction[] = [
          {
            label: t("accounts.spaces.download", "Download"),
            disabled: transfer.busy,
            onClick: () => void download(file),
          },
        ];
        if (canEdit) {
          actions.push({
            label: t("accounts.actions.delete", "Delete"),
            tone: "danger",
            onClick: () => setDeleting(file),
          });
        }
        return actions;
      },
    }),
  ];

  return (
    <>
      {canEdit && (
        <div className="accounts-toolbar">
          <FilePicker<true>
            multiple
            resetRef={clearPicker}
            loading={transfer.busy}
            leftSection={<Icon name="upload" size={16} />}
            inputProps={{
              "aria-label": t("accounts.spaces.upload", "Upload files"),
            }}
            onChange={(files) => void upload(files)}
          >
            {t("accounts.spaces.upload", "Upload files")}
          </FilePicker>
        </div>
      )}
      <ErrorNote>{transfer.error}</ErrorNote>
      {error && !data ? (
        <QueryNote error={error} onRetry={() => void refetch()} />
      ) : (
        <DataTable
          caption={t("accounts.spaces.files", "Files")}
          columns={columns}
          rows={data ?? []}
          rowKey={(file) => file.id}
          loading={isPending}
          skeletonRows={3}
          defaultSort={{ key: "name" }}
          empty={
            <SettingsEmptyState
              icon="file"
              title={t("accounts.spaces.noFilesTitle", "Nothing here yet")}
            >
              {canEdit
                ? t(
                    "accounts.spaces.noFilesEditor",
                    "Files you upload can be opened by every member.",
                  )
                : t(
                    "accounts.spaces.noFilesViewer",
                    "Files appear here once an editor uploads them.",
                  )}
            </SettingsEmptyState>
          }
        />
      )}
      {deleting && (
        <ConfirmDialog
          title={t("accounts.spaces.deleteFileTitle", "Delete this file?")}
          confirmLabel={t("accounts.spaces.deleteFileConfirm", "Delete file")}
          onClose={() => setDeleting(null)}
          onConfirm={async () => {
            await spacesClient.deleteFile(space.id, deleting.id);
            await reload();
          }}
        >
          {t(
            "accounts.spaces.deleteFileBody",
            "“{{name}}” is removed for every member. This cannot be undone.",
            { name: deleting.name },
          )}
        </ConfirmDialog>
      )}
    </>
  );
}
