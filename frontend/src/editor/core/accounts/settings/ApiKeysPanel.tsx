import { useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import { accountsClient } from "@editor/accounts/api/accountsClient";
import { describeError } from "@editor/accounts/api/errors";
import type { ApiKey, CreatedApiKey } from "@editor/accounts/api/types";
import { ConfirmDialog } from "@editor/accounts/components/ConfirmDialog";
import { FormDialog } from "@editor/accounts/components/FormDialog";
import { formatDay, formatTime } from "@editor/accounts/components/formatTime";
import { QueryNote } from "@editor/accounts/components/QueryNote";
import { useAction } from "@editor/accounts/components/useAction";
import { privateContentClassName } from "@editor/components/shared/privateContentClassName";
import { SettingsEmptyState } from "@editor/components/shared/config/SettingsEmptyState";
import { qk } from "@editor/query/keys";
import { Banner } from "@editor/ui/Banner";
import { Button } from "@editor/ui/Button";
import { CodeBlock } from "@editor/ui/CodeBlock";
import { column, DataTable } from "@editor/ui/DataTable";
import { FormField } from "@editor/ui/FormField";
import { Input } from "@editor/ui/Input";
import { Modal } from "@editor/ui/Modal";
import { Select } from "@editor/ui/Select";
import "@editor/accounts/accounts.css";

const DAY_MS = 24 * 60 * 60 * 1000;

export function ApiKeysPanel() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [creating, setCreating] = useState(false);
  const [revealed, setRevealed] = useState<CreatedApiKey | null>(null);
  const [revoking, setRevoking] = useState<ApiKey | null>(null);
  const { data, error, isPending, refetch } = useQuery({
    queryKey: qk.accountKeys(),
    queryFn: accountsClient.listKeys,
  });
  const reload = () =>
    queryClient.invalidateQueries({ queryKey: qk.accountKeys() });

  const now = Date.now();
  const columns = [
    column.entity<ApiKey>({
      key: "label",
      header: t("accounts.keys.name", "Name"),
      primary: (key) => key.label,
      note: (key) => `${key.prefix}…`,
      sortable: true,
      privateContent: true,
    }),
    column.muted<ApiKey>({
      key: "used",
      header: t("accounts.keys.lastUsed", "Last used"),
      get: (key) => formatTime(key.lastUsedAt),
      placeholder: t("accounts.time.never", "Never"),
    }),
    column.badge<ApiKey>({
      key: "expires",
      header: t("accounts.keys.expires", "Expires"),
      get: (key) => {
        const day = formatDay(key.expiresAt);
        if (!key.expiresAt || !day) {
          return {
            tone: "neutral",
            label: t("accounts.keys.noExpiry", "Does not expire"),
          };
        }
        return Date.parse(key.expiresAt) <= now
          ? { tone: "danger", label: t("accounts.keys.expired", "Expired") }
          : { tone: "success", label: day };
      },
    }),
    column.actions<ApiKey>({
      key: "actions",
      header: t("accounts.actions.column", "Actions"),
      get: (key) => [
        {
          label: t("accounts.keys.revoke", "Revoke"),
          tone: "danger",
          onClick: () => setRevoking(key),
        },
      ],
    }),
  ];

  return (
    <>
      <div className="accounts-toolbar">
        <Button onClick={() => setCreating(true)}>
          {t("accounts.keys.create", "Create a key")}
        </Button>
      </div>
      {error && !data ? (
        <QueryNote error={error} onRetry={() => void refetch()} />
      ) : (
        <DataTable
          caption={t("accounts.keys.title", "API keys")}
          columns={columns}
          rows={data ?? []}
          rowKey={(key) => key.id}
          loading={isPending}
          skeletonRows={2}
          empty={
            <SettingsEmptyState
              icon="key"
              title={t("accounts.keys.emptyTitle", "No keys yet")}
            >
              {t(
                "accounts.keys.emptyBody",
                "Create one when a script needs to use this server.",
              )}
            </SettingsEmptyState>
          }
        />
      )}
      {creating && (
        <CreateKeyDialog
          onClose={() => setCreating(false)}
          onCreated={(key) => {
            setCreating(false);
            setRevealed(key);
            void reload();
          }}
        />
      )}
      {revealed && (
        <RevealKeyDialog created={revealed} onClose={() => setRevealed(null)} />
      )}
      {revoking && (
        <ConfirmDialog
          title={t("accounts.keys.revokeTitle", "Revoke this key?")}
          confirmLabel={t("accounts.keys.revoke", "Revoke")}
          onClose={() => setRevoking(null)}
          onConfirm={async () => {
            await accountsClient.deleteKey(revoking.id);
            await reload();
          }}
        >
          {t(
            "accounts.keys.revokeBody",
            "Anything still using “{{label}}” stops working straight away.",
            { label: revoking.label },
          )}
        </ConfirmDialog>
      )}
    </>
  );
}

function CreateKeyDialog({
  onClose,
  onCreated,
}: {
  onClose: () => void;
  onCreated: (key: CreatedApiKey) => void;
}) {
  const { t } = useTranslation();
  const [label, setLabel] = useState("");
  const [days, setDays] = useState("90");
  const { busy, error, run } = useAction((failure) =>
    describeError(failure, t),
  );

  const create = () =>
    run(async () => {
      const lifetime = Number(days);
      onCreated(
        await accountsClient.createKey({
          label: label.trim(),
          expiresAt: lifetime
            ? new Date(Date.now() + lifetime * DAY_MS).toISOString()
            : null,
        }),
      );
    });

  return (
    <FormDialog
      title={t("accounts.keys.create", "Create a key")}
      submitLabel={t("accounts.keys.createSubmit", "Create key")}
      busy={busy}
      error={error}
      disabled={!label.trim()}
      onSubmit={() => void create()}
      onClose={onClose}
    >
      <FormField
        label={t("accounts.keys.name", "Name")}
        helperText={t(
          "accounts.keys.nameHelp",
          "Say what will use it, so you know later whether it is safe to revoke.",
        )}
      >
        <Input
          value={label}
          onChange={(event) => setLabel(event.target.value)}
        />
      </FormField>
      <FormField label={t("accounts.keys.lifetime", "Works for")}>
        <Select
          value={days}
          onChange={(value) => setDays(value ?? "90")}
          allowDeselect={false}
          options={[
            { value: "30", label: t("accounts.keys.days30", "30 days") },
            { value: "90", label: t("accounts.keys.days90", "90 days") },
            { value: "365", label: t("accounts.keys.days365", "One year") },
            {
              value: "0",
              label: t("accounts.keys.untilRevoked", "Until I revoke it"),
            },
          ]}
        />
      </FormField>
    </FormDialog>
  );
}

/** The only time the key is on screen. Closing takes a deliberate click, never a stray one. */
function RevealKeyDialog({
  created,
  onClose,
}: {
  created: CreatedApiKey;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  return (
    <Modal
      open
      onClose={onClose}
      disableBackdropClose
      disableEscapeClose
      title={t("accounts.keys.revealTitle", "Copy your new key")}
      footer={
        <Button onClick={onClose}>
          {t("accounts.keys.revealDone", "I have saved it")}
        </Button>
      }
    >
      <div className="accounts-form">
        <Banner
          tone="warning"
          description={t(
            "accounts.keys.revealWarning",
            "This is the only time the key is shown. The server keeps no copy it could show you again.",
          )}
        />
        <CodeBlock
          className={privateContentClassName}
          code={created.key}
          caption={created.label}
        />
      </div>
    </Modal>
  );
}
