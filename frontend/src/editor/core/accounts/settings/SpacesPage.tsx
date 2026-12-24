import { useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import { describeError } from "@editor/accounts/api/errors";
import { spacesClient } from "@editor/accounts/api/spacesClient";
import type { Space } from "@editor/accounts/api/types";
import { ConfirmDialog } from "@editor/accounts/components/ConfirmDialog";
import { FormDialog } from "@editor/accounts/components/FormDialog";
import { spaceRoleLabel } from "@editor/accounts/components/labels";
import { QueryNote } from "@editor/accounts/components/QueryNote";
import { useAction } from "@editor/accounts/components/useAction";
import { SpaceFiles } from "@editor/accounts/settings/SpaceFiles";
import { SpaceMembers } from "@editor/accounts/settings/SpaceMembers";
import { PrivateContent } from "@editor/components/shared/PrivateContent";
import { SettingsCard } from "@editor/components/shared/config/SettingsCard";
import { SettingsEmptyState } from "@editor/components/shared/config/SettingsEmptyState";
import { qk } from "@editor/query/keys";
import { Button } from "@editor/ui/Button";
import { column, DataTable } from "@editor/ui/DataTable";
import { FormField } from "@editor/ui/FormField";
import { Icon } from "@editor/ui/Icon";
import { Input } from "@editor/ui/Input";
import "@editor/accounts/accounts.css";

export default function SpacesPage() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [openId, setOpenId] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  const { data, error, isPending, refetch } = useQuery({
    queryKey: qk.spaces(),
    queryFn: spacesClient.list,
  });
  const reload = () => queryClient.invalidateQueries({ queryKey: qk.spaces() });
  const open = data?.find((space) => space.id === openId);

  if (open) {
    return (
      <SpaceView
        key={open.id}
        space={open}
        onBack={() => setOpenId(null)}
        onChanged={reload}
      />
    );
  }

  const columns = [
    column.entity<Space>({
      key: "name",
      header: t("accounts.spaces.name", "Name"),
      primary: (space) => space.name,
      sortable: true,
      privateContent: true,
    }),
    column.text<Space>({
      key: "role",
      header: t("accounts.spaces.yourRole", "Your role"),
      get: (space) => spaceRoleLabel(space.role, t),
    }),
    column.number<Space>({
      key: "members",
      header: t("accounts.spaces.members", "Members"),
      get: (space) => space.members.length,
    }),
  ];

  return (
    <div className="settings-section-container accounts-page">
      <div className="accounts-toolbar">
        <Button
          leftSection={<Icon name="folder-plus" size={16} />}
          onClick={() => setCreating(true)}
        >
          {t("accounts.spaces.create", "Create a space")}
        </Button>
      </div>
      {error && !data ? (
        <QueryNote error={error} onRetry={() => void refetch()} />
      ) : (
        <DataTable
          caption={t("accounts.nav.spaces", "Spaces")}
          columns={columns}
          rows={data ?? []}
          rowKey={(space) => space.id}
          onRowClick={(space) => setOpenId(space.id)}
          rowAffordance="chevron"
          loading={isPending}
          skeletonRows={3}
          defaultSort={{ key: "name" }}
          empty={
            <SettingsEmptyState
              icon="folders"
              title={t("accounts.spaces.emptyTitle", "No spaces yet")}
            >
              {t(
                "accounts.spaces.emptyBody",
                "Create one to keep files on this server and work on them with other people.",
              )}
            </SettingsEmptyState>
          }
        />
      )}
      {creating && (
        <SpaceNameDialog
          title={t("accounts.spaces.create", "Create a space")}
          submitLabel={t("accounts.spaces.createSubmit", "Create")}
          onClose={() => setCreating(false)}
          onSubmit={async (name) => {
            await spacesClient.create(name);
            await reload();
          }}
        />
      )}
    </div>
  );
}

function SpaceView({
  space,
  onBack,
  onChanged,
}: {
  space: Space;
  onBack: () => void;
  onChanged: () => Promise<void>;
}) {
  const { t } = useTranslation();
  const [dialog, setDialog] = useState<"rename" | "delete" | null>(null);
  const isOwner = space.role === "OWNER";
  const close = () => setDialog(null);

  return (
    <div className="settings-section-container accounts-page">
      <div className="accounts-toolbar">
        <Button
          variant="tertiary"
          accent="neutral"
          leftSection={<Icon name="arrow-left" size={16} />}
          onClick={onBack}
        >
          {t("accounts.spaces.back", "All spaces")}
        </Button>
        {isOwner && (
          <>
            <Button
              className="accounts-toolbar__end"
              variant="secondary"
              accent="neutral"
              onClick={() => setDialog("rename")}
            >
              {t("accounts.spaces.rename", "Rename")}
            </Button>
            <Button
              variant="secondary"
              accent="danger"
              onClick={() => setDialog("delete")}
            >
              {t("accounts.actions.delete", "Delete")}
            </Button>
          </>
        )}
      </div>
      <h2 className="accounts-space-name">
        <PrivateContent>{space.name}</PrivateContent>
      </h2>
      <SettingsCard
        id="space-files"
        title={t("accounts.spaces.files", "Files")}
      >
        <SpaceFiles space={space} />
      </SettingsCard>
      <SettingsCard
        id="space-members"
        title={t("accounts.spaces.members", "Members")}
        description={t(
          "accounts.spaces.rolesHelp",
          "Viewers can download files. Editors can also add and delete them. Owners can also manage the space and its members.",
        )}
      >
        <SpaceMembers space={space} onChanged={onChanged} />
      </SettingsCard>
      {dialog === "rename" && (
        <SpaceNameDialog
          title={t("accounts.spaces.renameTitle", "Rename this space")}
          submitLabel={t("accounts.actions.save", "Save")}
          initialName={space.name}
          onClose={close}
          onSubmit={async (name) => {
            await spacesClient.rename(space.id, name);
            await onChanged();
          }}
        />
      )}
      {dialog === "delete" && (
        <ConfirmDialog
          title={t("accounts.spaces.deleteTitle", "Delete “{{name}}”?", {
            name: space.name,
          })}
          confirmLabel={t("accounts.spaces.deleteConfirm", "Delete space")}
          onClose={close}
          onConfirm={async () => {
            await spacesClient.remove(space.id);
            await onChanged();
          }}
        >
          {t(
            "accounts.spaces.deleteBody",
            "Every file in it is deleted from the server for everyone. This cannot be undone.",
          )}
        </ConfirmDialog>
      )}
    </div>
  );
}

function SpaceNameDialog({
  title,
  submitLabel,
  initialName = "",
  onSubmit,
  onClose,
}: {
  title: string;
  submitLabel: string;
  initialName?: string;
  onSubmit: (name: string) => Promise<void>;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const [name, setName] = useState(initialName);
  const { busy, error, run } = useAction((failure) =>
    describeError(failure, t),
  );
  const trimmed = name.trim();
  return (
    <FormDialog
      title={title}
      submitLabel={submitLabel}
      busy={busy}
      error={error}
      disabled={!trimmed || trimmed === initialName}
      onSubmit={async () => {
        if (await run(() => onSubmit(trimmed))) onClose();
      }}
      onClose={onClose}
    >
      <FormField label={t("accounts.spaces.name", "Name")}>
        <Input value={name} onChange={(event) => setName(event.target.value)} />
      </FormField>
    </FormDialog>
  );
}
