import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import { accountsClient } from "@editor/accounts/api/accountsClient";
import { describeError } from "@editor/accounts/api/errors";
import { spacesClient } from "@editor/accounts/api/spacesClient";
import type { Space, SpaceMember, SpaceRole } from "@editor/accounts/api/types";
import { ErrorNote } from "@editor/accounts/components/ErrorNote";
import { FormDialog } from "@editor/accounts/components/FormDialog";
import { nameOf, spaceRoleLabel } from "@editor/accounts/components/labels";
import { useAction } from "@editor/accounts/components/useAction";
import { useAccountSession } from "@editor/accounts/session/AccountSessionContext";
import { qk } from "@editor/query/keys";
import { Button } from "@editor/ui/Button";
import { column, DataTable } from "@editor/ui/DataTable";
import { FormField } from "@editor/ui/FormField";
import { Icon } from "@editor/ui/Icon";
import { Input } from "@editor/ui/Input";
import { Select } from "@editor/ui/Select";
import "@editor/accounts/accounts.css";

const ROLES: SpaceRole[] = ["VIEWER", "EDITOR", "OWNER"];

function isSpaceRole(value: string | null): value is SpaceRole {
  return ROLES.some((role) => role === value);
}

export function SpaceMembers({
  space,
  onChanged,
}: {
  space: Space;
  onChanged: () => Promise<void>;
}) {
  const { t } = useTranslation();
  const { account: self } = useAccountSession();
  const [adding, setAdding] = useState(false);
  const isOwner = space.role === "OWNER";
  const { busy, error, run } = useAction((failure) =>
    describeError(failure, t, {
      "409": t(
        "accounts.spaces.lastOwner",
        "A space needs an owner. Make somebody else an owner first.",
      ),
    }),
  );
  const change = (work: () => Promise<void>) =>
    void run(async () => {
      await work();
      await onChanged();
    });

  const roleOptions = ROLES.map((role) => ({
    value: role,
    label: spaceRoleLabel(role, t),
  }));

  const columns = [
    column.entity<SpaceMember>({
      key: "name",
      header: t("accounts.people.person", "Person"),
      primary: nameOf,
      suffix: (member) =>
        member.accountId === self?.id
          ? t("accounts.people.you", "(you)")
          : null,
      note: (member) => (member.displayName ? member.username : null),
      sortable: true,
      privateContent: true,
    }),
    isOwner
      ? column.select<SpaceMember>({
          key: "role",
          header: t("accounts.fields.role", "Role"),
          get: (member) => ({
            value: member.role,
            options: roleOptions,
            disabled: busy,
            ariaLabel: t("accounts.spaces.roleOf", "Role of {{name}}", {
              name: nameOf(member),
            }),
          }),
          onChange: (member, role) => {
            if (!isSpaceRole(role) || role === member.role) return;
            change(() =>
              spacesClient.setMemberRole(space.id, member.accountId, role),
            );
          },
        })
      : column.text<SpaceMember>({
          key: "role",
          header: t("accounts.fields.role", "Role"),
          get: (member) => spaceRoleLabel(member.role, t),
        }),
    ...(isOwner
      ? [
          column.actions<SpaceMember>({
            key: "actions",
            header: t("accounts.actions.column", "Actions"),
            get: (member) => [
              {
                label: t("accounts.spaces.removeMember", "Remove"),
                tone: "danger",
                disabled: busy,
                onClick: () =>
                  change(() =>
                    spacesClient.removeMember(space.id, member.accountId),
                  ),
              },
            ],
          }),
        ]
      : []),
  ];

  return (
    <>
      {isOwner && (
        <div className="accounts-toolbar">
          <Button
            leftSection={<Icon name="user-plus" size={16} />}
            onClick={() => setAdding(true)}
          >
            {t("accounts.spaces.addMember", "Add a member")}
          </Button>
        </div>
      )}
      <ErrorNote>{error}</ErrorNote>
      <DataTable
        caption={t("accounts.spaces.members", "Members")}
        columns={columns}
        rows={space.members}
        rowKey={(member) => member.accountId}
        defaultSort={{ key: "name" }}
      />
      {adding && (
        <AddMemberDialog
          space={space}
          onClose={() => setAdding(false)}
          onAdded={onChanged}
        />
      )}
    </>
  );
}

function AddMemberDialog({
  space,
  onClose,
  onAdded,
}: {
  space: Space;
  onClose: () => void;
  onAdded: () => Promise<void>;
}) {
  const { t } = useTranslation();
  const { account: self } = useAccountSession();
  const isAdmin = self?.role === "ADMIN";
  const [username, setUsername] = useState("");
  const [role, setRole] = useState<SpaceRole>("VIEWER");
  // Only administrators may list accounts; everyone else types a username.
  const people = useQuery({
    queryKey: qk.accountPeople(),
    queryFn: accountsClient.listAccounts,
    enabled: isAdmin,
  });
  const { busy, error, run } = useAction((failure) =>
    describeError(failure, t, {
      account_unknown: t(
        "accounts.spaces.unknownAccount",
        "Nobody here has that username. Check it with the person you are adding.",
      ),
      already_member: t(
        "accounts.spaces.alreadyMember",
        "That person is already in this space.",
      ),
    }),
  );

  const present = new Set(space.members.map((member) => member.accountId));
  const candidates = (people.data ?? [])
    .filter((person) => person.enabled && !present.has(person.id))
    .map((person) => ({
      value: person.username,
      label: person.displayName
        ? `${person.displayName} (${person.username})`
        : person.username,
    }));
  const pickFromList = isAdmin && !people.error;

  return (
    <FormDialog
      title={t("accounts.spaces.addMember", "Add a member")}
      submitLabel={t("accounts.people.addSubmit", "Add")}
      busy={busy}
      error={error}
      disabled={!username.trim()}
      onSubmit={async () => {
        const added = await run(async () => {
          await spacesClient.addMember(space.id, username.trim(), role);
          await onAdded();
        });
        if (added) onClose();
      }}
      onClose={onClose}
    >
      {pickFromList ? (
        <FormField label={t("accounts.people.person", "Person")}>
          <Select
            searchable
            value={username || null}
            onChange={(value) => setUsername(value ?? "")}
            options={candidates}
            nothingFoundMessage={t(
              "accounts.people.noMatchTitle",
              "Nobody matches",
            )}
          />
        </FormField>
      ) : (
        <FormField
          label={t("accounts.fields.username", "Username")}
          helperText={t(
            "accounts.spaces.usernameHelp",
            "Type the whole username the person signs in with.",
          )}
        >
          <Input
            autoComplete="off"
            spellCheck={false}
            value={username}
            onChange={(event) => setUsername(event.target.value)}
          />
        </FormField>
      )}
      <FormField label={t("accounts.fields.role", "Role")}>
        <Select
          value={role}
          onChange={(value) => {
            if (isSpaceRole(value)) setRole(value);
          }}
          allowDeselect={false}
          options={ROLES.map((value) => ({
            value,
            label: spaceRoleLabel(value, t),
          }))}
        />
      </FormField>
    </FormDialog>
  );
}
