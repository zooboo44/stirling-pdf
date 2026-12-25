import { useState } from "react";
import { useTranslation } from "react-i18next";
import { accountsClient } from "@editor/accounts/api/accountsClient";
import { describeError } from "@editor/accounts/api/errors";
import type { Account, AccountRole } from "@editor/accounts/api/types";
import { FormDialog } from "@editor/accounts/components/FormDialog";
import { nameOf, roleLabel } from "@editor/accounts/components/labels";
import { PasswordInput } from "@editor/accounts/components/PasswordInput";
import { useAction } from "@editor/accounts/components/useAction";
import { passwordHint, passwordProblem } from "@editor/accounts/passwordRules";
import { alert } from "@editor/components/toast";
import { FormField } from "@editor/ui/FormField";
import { Input } from "@editor/ui/Input";
import { Select } from "@editor/ui/Select";

interface DialogProps {
  onClose: () => void;
  onSaved: () => Promise<void>;
}

function RoleSelect({
  value,
  onChange,
  ...field
}: {
  value: AccountRole;
  onChange: (role: AccountRole) => void;
  id?: string;
  "aria-describedby"?: string;
}) {
  const { t } = useTranslation();
  return (
    <Select
      {...field}
      value={value}
      onChange={(role) => onChange(role === "ADMIN" ? "ADMIN" : "MEMBER")}
      allowDeselect={false}
      options={[
        { value: "MEMBER", label: roleLabel("MEMBER", t) },
        { value: "ADMIN", label: roleLabel("ADMIN", t) },
      ]}
    />
  );
}

export function AddPersonDialog({ onClose, onSaved }: DialogProps) {
  const { t } = useTranslation();
  const [username, setUsername] = useState("");
  const [displayName, setDisplayName] = useState("");
  const [email, setEmail] = useState("");
  const [role, setRole] = useState<AccountRole>("MEMBER");
  const [password, setPassword] = useState("");
  const [checked, setChecked] = useState(false);
  const { busy, error, run } = useAction((failure) =>
    describeError(failure, t, {
      username_taken: t(
        "accounts.people.usernameTaken",
        "Somebody already uses that username.",
      ),
    }),
  );
  const problems = {
    username: username.trim()
      ? null
      : t("accounts.fields.required", "Fill this in to continue."),
    password: passwordProblem(password, t),
  };

  const save = async () => {
    setChecked(true);
    if (problems.username || problems.password) return;
    const added = await run(() =>
      accountsClient.createAccount({
        username: username.trim(),
        displayName: displayName.trim() || undefined,
        email: email.trim() || undefined,
        role,
        password,
        mustChangePassword: true,
      }),
    );
    if (added) await onSaved();
  };

  return (
    <FormDialog
      title={t("accounts.people.add", "Add a person")}
      submitLabel={t("accounts.people.addSubmit", "Add")}
      busy={busy}
      error={error}
      onSubmit={() => void save()}
      onClose={onClose}
    >
      <FormField
        label={t("accounts.fields.username", "Username")}
        error={checked ? problems.username : null}
        required
      >
        <Input
          autoComplete="off"
          autoCapitalize="none"
          spellCheck={false}
          value={username}
          onChange={(event) => setUsername(event.target.value)}
        />
      </FormField>
      <FormField label={t("accounts.fields.displayName", "Display name")}>
        <Input
          autoComplete="off"
          value={displayName}
          onChange={(event) => setDisplayName(event.target.value)}
        />
      </FormField>
      <FormField label={t("accounts.fields.email", "Email")}>
        <Input
          type="email"
          autoComplete="off"
          value={email}
          onChange={(event) => setEmail(event.target.value)}
        />
      </FormField>
      <FormField
        label={t("accounts.fields.role", "Role")}
        helperText={t(
          "accounts.people.roleHelp",
          "Administrators manage people and can read the audit log.",
        )}
      >
        <RoleSelect value={role} onChange={setRole} />
      </FormField>
      <FormField
        label={t("accounts.people.firstPassword", "First password")}
        helperText={`${passwordHint(t)} ${t(
          "accounts.people.firstPasswordHelp",
          "They choose their own when they first sign in.",
        )}`}
        error={checked ? problems.password : null}
        required
      >
        <PasswordInput
          autoComplete="new-password"
          value={password}
          onChange={(event) => setPassword(event.target.value)}
        />
      </FormField>
    </FormDialog>
  );
}

export function EditPersonDialog({
  person,
  lastAdminMessage,
  onClose,
  onSaved,
}: DialogProps & { person: Account; lastAdminMessage: string }) {
  const { t } = useTranslation();
  const [displayName, setDisplayName] = useState(person.displayName ?? "");
  const [email, setEmail] = useState(person.email ?? "");
  const [role, setRole] = useState(person.role);
  const { busy, error, run } = useAction((failure) =>
    describeError(failure, t, { last_admin: lastAdminMessage }),
  );

  const save = async () => {
    const done = await run(() =>
      accountsClient.updateAccount(person.id, {
        displayName: displayName.trim(),
        email: email.trim(),
        role,
      }),
    );
    if (done) await onSaved();
  };

  return (
    <FormDialog
      title={t("accounts.people.editTitle", "Edit {{name}}", {
        name: nameOf(person),
      })}
      submitLabel={t("accounts.actions.save", "Save")}
      busy={busy}
      error={error}
      onSubmit={() => void save()}
      onClose={onClose}
    >
      <FormField label={t("accounts.fields.displayName", "Display name")}>
        <Input
          autoComplete="off"
          value={displayName}
          onChange={(event) => setDisplayName(event.target.value)}
        />
      </FormField>
      <FormField label={t("accounts.fields.email", "Email")}>
        <Input
          type="email"
          autoComplete="off"
          value={email}
          onChange={(event) => setEmail(event.target.value)}
        />
      </FormField>
      <FormField
        label={t("accounts.fields.role", "Role")}
        helperText={t(
          "accounts.people.roleHelp",
          "Administrators manage people and can read the audit log.",
        )}
      >
        <RoleSelect value={role} onChange={setRole} />
      </FormField>
    </FormDialog>
  );
}

export function ResetPasswordDialog({
  person,
  onClose,
  onSaved,
}: DialogProps & { person: Account }) {
  const { t } = useTranslation();
  const [password, setPassword] = useState("");
  const [checked, setChecked] = useState(false);
  const { busy, error, run } = useAction((failure) =>
    describeError(failure, t),
  );
  const problem = passwordProblem(password, t);

  const save = async () => {
    setChecked(true);
    if (problem) return;
    const done = await run(() =>
      accountsClient.resetPassword(person.id, password),
    );
    if (!done) return;
    alert({
      alertType: "success",
      title: t("accounts.people.resetDone", "Temporary password set"),
    });
    await onSaved();
  };

  return (
    <FormDialog
      title={t("accounts.people.resetTitle", "Reset password for {{name}}", {
        name: nameOf(person),
      })}
      submitLabel={t("accounts.people.resetSubmit", "Set password")}
      busy={busy}
      error={error}
      onSubmit={() => void save()}
      onClose={onClose}
    >
      <FormField
        label={t("accounts.people.temporaryPassword", "Temporary password")}
        helperText={`${passwordHint(t)} ${t(
          "accounts.people.resetHelp",
          "Pass it on yourself. They replace it at their next sign-in. Their API keys stop working.",
        )}`}
        error={checked ? problem : null}
      >
        <PasswordInput
          autoComplete="new-password"
          value={password}
          onChange={(event) => setPassword(event.target.value)}
        />
      </FormField>
    </FormDialog>
  );
}
