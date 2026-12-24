import { useState, type FormEvent } from "react";
import { useTranslation } from "react-i18next";
import { accountsClient } from "@editor/accounts/api/accountsClient";
import { describeError } from "@editor/accounts/api/errors";
import type { Account } from "@editor/accounts/api/types";
import { ChangePasswordForm } from "@editor/accounts/components/ChangePasswordForm";
import { ErrorNote } from "@editor/accounts/components/ErrorNote";
import { formatTime } from "@editor/accounts/components/formatTime";
import { roleLabel } from "@editor/accounts/components/labels";
import { useAction } from "@editor/accounts/components/useAction";
import { useAccountSession } from "@editor/accounts/session/AccountSessionContext";
import { ApiKeysPanel } from "@editor/accounts/settings/ApiKeysPanel";
import { PrivateContent } from "@editor/components/shared/PrivateContent";
import { SettingsCard } from "@editor/components/shared/config/SettingsCard";
import { alert } from "@editor/components/toast";
import { withBasePath } from "@editor/constants/app";
import { useAccountLogout } from "@editor/extensions/accountLogout";
import { Button } from "@editor/ui/Button";
import { FormField } from "@editor/ui/FormField";
import { Input } from "@editor/ui/Input";
import "@editor/accounts/accounts.css";

export default function MyAccountPage() {
  const { t } = useTranslation();
  const { account, refresh, signOut } = useAccountSession();
  const accountLogout = useAccountLogout();
  const leaving = useAction((failure) => describeError(failure, t));
  if (!account) return null;

  const leave = () =>
    accountLogout({
      signOut,
      redirectToLogin: () => window.location.assign(withBasePath("/login")),
    });

  return (
    <div className="settings-section-container accounts-page">
      <SettingsCard id="profile" title={t("accounts.mine.profile", "Profile")}>
        <dl className="accounts-facts">
          <dt>{t("accounts.fields.username", "Username")}</dt>
          <dd>
            <PrivateContent>{account.username}</PrivateContent>
          </dd>
          <dt>{t("accounts.fields.role", "Role")}</dt>
          <dd>{roleLabel(account.role, t)}</dd>
          <dt>{t("accounts.mine.lastSignIn", "Last sign-in")}</dt>
          <dd>
            {formatTime(account.lastSignInAt) ??
              t("accounts.time.never", "Never")}
          </dd>
          <dt>{t("accounts.fields.accountId", "Account ID")}</dt>
          <dd>
            <code>{account.id}</code>
          </dd>
        </dl>
        <p className="accounts-text">
          {t(
            "accounts.mine.accountIdHelp",
            "Give your account ID to someone who wants to add you to a space.",
          )}
        </p>
        {/* Remounts with fresh values once a save has been read back. */}
        <ProfileForm
          key={`${account.displayName}|${account.email}`}
          account={account}
          onSaved={refresh}
        />
      </SettingsCard>

      <SettingsCard
        id="password"
        title={t("accounts.fields.password", "Password")}
      >
        {account.hasPassword === false ? (
          <p className="accounts-text">
            {t(
              "accounts.mine.noPassword",
              "You sign in through a provider, so there is no password to change here.",
            )}
          </p>
        ) : (
          <div className="accounts-narrow">
            <ChangePasswordForm
              submitLabel={t("accounts.mine.changePassword", "Change password")}
              onChanged={async () => {
                alert({
                  alertType: "success",
                  title: t(
                    "accounts.mine.passwordChanged",
                    "Your password was changed",
                  ),
                });
                await refresh().catch(() => {});
              }}
            />
          </div>
        )}
      </SettingsCard>

      <SettingsCard
        id="api-keys"
        title={t("accounts.keys.title", "API keys")}
        description={t(
          "accounts.keys.about",
          "A key lets a script or another program use this server as you. Send it in the X-API-KEY header.",
        )}
      >
        <ApiKeysPanel />
      </SettingsCard>

      <SettingsCard
        id="sign-out"
        title={t("accounts.mine.signOut", "Sign out")}
      >
        <p className="accounts-text">
          {t(
            "accounts.mine.signOutHelp",
            "Files you opened stay in this browser. Remove them first if you share this computer.",
          )}
        </p>
        <ErrorNote>{leaving.error}</ErrorNote>
        <div>
          <Button
            variant="secondary"
            accent="neutral"
            loading={leaving.busy}
            onClick={() => void leaving.run(leave)}
          >
            {t("accounts.mine.signOut", "Sign out")}
          </Button>
        </div>
      </SettingsCard>
    </div>
  );
}

function ProfileForm({
  account,
  onSaved,
}: {
  account: Account;
  onSaved: () => Promise<void>;
}) {
  const { t } = useTranslation();
  const [displayName, setDisplayName] = useState(account.displayName ?? "");
  const [email, setEmail] = useState(account.email ?? "");
  const { busy, error, run } = useAction((failure) =>
    describeError(failure, t),
  );
  const unchanged =
    displayName.trim() === (account.displayName ?? "") &&
    email.trim() === (account.email ?? "");

  const save = async (event: FormEvent) => {
    event.preventDefault();
    if (busy || unchanged) return;
    const saved = await run(async () => {
      await accountsClient.updateProfile({
        displayName: displayName.trim(),
        email: email.trim(),
      });
      await onSaved();
    });
    if (saved) {
      alert({
        alertType: "success",
        title: t("accounts.mine.profileSaved", "Profile saved"),
      });
    }
  };

  return (
    <form
      className="accounts-form accounts-narrow"
      onSubmit={(event) => void save(event)}
      noValidate
    >
      <FormField
        label={t("accounts.fields.displayName", "Display name")}
        helperText={t(
          "accounts.mine.displayNameHelp",
          "Shown to other people here. Leave it empty to use your username.",
        )}
      >
        <Input
          name="name"
          autoComplete="name"
          value={displayName}
          onChange={(event) => setDisplayName(event.target.value)}
        />
      </FormField>
      <FormField label={t("accounts.fields.email", "Email")}>
        <Input
          name="email"
          type="email"
          autoComplete="email"
          value={email}
          onChange={(event) => setEmail(event.target.value)}
        />
      </FormField>
      <ErrorNote>{error}</ErrorNote>
      <div>
        <Button type="submit" loading={busy} disabled={unchanged}>
          {t("accounts.mine.saveProfile", "Save profile")}
        </Button>
      </div>
    </form>
  );
}
