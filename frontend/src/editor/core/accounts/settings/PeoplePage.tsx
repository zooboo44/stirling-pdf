import { useMemo, useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import type { TFunction } from "i18next";
import { useTranslation } from "react-i18next";
import { accountsClient } from "@editor/accounts/api/accountsClient";
import { describeError } from "@editor/accounts/api/errors";
import type { Account } from "@editor/accounts/api/types";
import { ConfirmDialog } from "@editor/accounts/components/ConfirmDialog";
import { ErrorNote } from "@editor/accounts/components/ErrorNote";
import { formatTime } from "@editor/accounts/components/formatTime";
import { nameOf, roleLabel } from "@editor/accounts/components/labels";
import { QueryNote } from "@editor/accounts/components/QueryNote";
import { useAction } from "@editor/accounts/components/useAction";
import { useAccountSession } from "@editor/accounts/session/AccountSessionContext";
import {
  AddPersonDialog,
  EditPersonDialog,
  ResetPasswordDialog,
} from "@editor/accounts/settings/PersonDialogs";
import { SettingsEmptyState } from "@editor/components/shared/config/SettingsEmptyState";
import { qk } from "@editor/query/keys";
import { Button } from "@editor/ui/Button";
import { column, DataTable } from "@editor/ui/DataTable";
import { Icon } from "@editor/ui/Icon";
import { Input } from "@editor/ui/Input";
import type { StatusTone } from "@editor/ui/StatusBadge";
import "@editor/accounts/accounts.css";

type OpenDialog =
  | { kind: "add" }
  | { kind: "edit" | "reset" | "delete"; person: Account };

function matches(person: Account, search: string): boolean {
  const wanted = search.trim().toLowerCase();
  return [person.username, person.displayName, person.email].some((text) =>
    text?.toLowerCase().includes(wanted),
  );
}

function standing(
  person: Account,
  t: TFunction,
): { tone: StatusTone; label: string } {
  if (!person.enabled) {
    return {
      tone: "neutral",
      label: t("accounts.people.disabled", "Disabled"),
    };
  }
  if (person.locked) {
    return { tone: "warning", label: t("accounts.people.locked", "Locked") };
  }
  return { tone: "success", label: t("accounts.people.active", "Active") };
}

export default function PeoplePage() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const { account: self, refresh } = useAccountSession();
  const [search, setSearch] = useState("");
  const [dialog, setDialog] = useState<OpenDialog | null>(null);
  const { data, error, isPending, refetch } = useQuery({
    queryKey: qk.accountPeople(),
    queryFn: accountsClient.listAccounts,
  });
  const lastAdmin = t(
    "accounts.people.lastAdmin",
    "Somebody has to stay in charge: this is the only administrator who can still sign in.",
  );
  const toggling = useAction((failure) =>
    describeError(failure, t, { last_admin: lastAdmin }),
  );

  const people = useMemo(
    () => (data ?? []).filter((person) => matches(person, search)),
    [data, search],
  );

  const reload = async (changed?: Account) => {
    await queryClient.invalidateQueries({ queryKey: qk.accountPeople() });
    if (changed?.id === self?.id) await refresh();
  };
  const setEnabled = (person: Account, enabled: boolean) =>
    toggling.run(async () => {
      await accountsClient.updateAccount(person.id, { enabled });
      await reload(person);
    });

  const columns = [
    column.entity<Account>({
      key: "name",
      header: t("accounts.people.person", "Person"),
      primary: nameOf,
      suffix: (person) =>
        person.id === self?.id ? t("accounts.people.you", "(you)") : null,
      note: (person) =>
        [person.displayName ? person.username : null, person.email]
          .filter(Boolean)
          .join(" · "),
      sortable: true,
      privateContent: true,
    }),
    column.text<Account>({
      key: "role",
      header: t("accounts.fields.role", "Role"),
      get: (person) => roleLabel(person.role, t),
      sortable: true,
    }),
    column.badge<Account>({
      key: "state",
      header: t("accounts.people.state", "Status"),
      get: (person) => standing(person, t),
    }),
    column.muted<Account>({
      key: "lastSignIn",
      header: t("accounts.mine.lastSignIn", "Last sign-in"),
      get: (person) => formatTime(person.lastSignInAt),
      sortBy: (person) => person.lastSignInAt ?? "",
      placeholder: t("accounts.time.never", "Never"),
      sortable: true,
    }),
    column.actions<Account>({
      key: "actions",
      header: t("accounts.actions.column", "Actions"),
      get: (person) => [
        {
          label: t("accounts.people.actionsFor", "Actions for {{name}}", {
            name: nameOf(person),
          }),
          glyph: "kebab",
          iconOnly: true,
          menu: [
            {
              label: t("accounts.people.edit", "Edit"),
              onClick: () => setDialog({ kind: "edit", person }),
            },
            {
              label: t("accounts.people.reset", "Reset password"),
              onClick: () => setDialog({ kind: "reset", person }),
            },
            {
              label: person.enabled
                ? t("accounts.people.disable", "Disable")
                : t("accounts.people.enable", "Enable"),
              // Locking yourself out from inside the app is never what was meant.
              disabled: toggling.busy || person.id === self?.id,
              onClick: () => void setEnabled(person, !person.enabled),
            },
            {
              label: t("accounts.actions.delete", "Delete"),
              tone: "danger",
              dividerBefore: true,
              disabled: person.id === self?.id,
              onClick: () => setDialog({ kind: "delete", person }),
            },
          ],
        },
      ],
    }),
  ];

  const close = () => setDialog(null);
  const saved = async (changed?: Account) => {
    close();
    await reload(changed);
  };

  return (
    <div className="settings-section-container accounts-page">
      <div className="accounts-toolbar">
        <Input
          className="accounts-toolbar__grow"
          type="search"
          leadingIcon={<Icon name="search" size={16} />}
          aria-label={t("accounts.people.search", "Search people")}
          placeholder={t(
            "accounts.people.searchHint",
            "Name, username or email",
          )}
          value={search}
          onChange={(event) => setSearch(event.target.value)}
        />
        <Button
          className="accounts-toolbar__end"
          leftSection={<Icon name="user-plus" size={16} />}
          onClick={() => setDialog({ kind: "add" })}
        >
          {t("accounts.people.add", "Add a person")}
        </Button>
      </div>
      <ErrorNote>{toggling.error}</ErrorNote>
      {error && !data ? (
        <QueryNote error={error} onRetry={() => void refetch()} />
      ) : (
        <DataTable
          caption={t("accounts.nav.people", "People")}
          columns={columns}
          rows={people}
          rowKey={(person) => person.id}
          loading={isPending}
          defaultSort={{ key: "name" }}
          empty={
            <SettingsEmptyState
              icon="search"
              title={t("accounts.people.noMatchTitle", "Nobody matches")}
            >
              {t(
                "accounts.people.noMatchBody",
                "Try part of a name, a username or an email address.",
              )}
            </SettingsEmptyState>
          }
        />
      )}
      {dialog?.kind === "add" && (
        <AddPersonDialog onClose={close} onSaved={() => saved()} />
      )}
      {dialog?.kind === "edit" && (
        <EditPersonDialog
          person={dialog.person}
          lastAdminMessage={lastAdmin}
          onClose={close}
          onSaved={() => saved(dialog.person)}
        />
      )}
      {dialog?.kind === "reset" && (
        <ResetPasswordDialog
          person={dialog.person}
          onClose={close}
          onSaved={() => saved(dialog.person)}
        />
      )}
      {dialog?.kind === "delete" && (
        <ConfirmDialog
          title={t("accounts.people.deleteTitle", "Delete {{name}}?", {
            name: nameOf(dialog.person),
          })}
          confirmLabel={t("accounts.people.deleteConfirm", "Delete account")}
          known={{ last_admin: lastAdmin }}
          onClose={close}
          onConfirm={async () => {
            await accountsClient.deleteAccount(dialog.person.id);
            await reload();
          }}
        >
          {t(
            "accounts.people.deleteBody",
            "The account and its API keys are removed for good. To keep someone out for a while, disable the account instead.",
          )}
        </ConfirmDialog>
      )}
    </div>
  );
}
