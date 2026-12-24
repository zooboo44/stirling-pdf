import { useTranslation } from "react-i18next";
import type { Account } from "@editor/accounts/api/types";
import { ChangePasswordForm } from "@editor/accounts/components/ChangePasswordForm";
import { ErrorNote } from "@editor/accounts/components/ErrorNote";
import { useAction } from "@editor/accounts/components/useAction";
import { describeError } from "@editor/accounts/api/errors";
import { EntryLayout } from "@editor/accounts/entry/EntryLayout";
import { useAccountSession } from "@editor/accounts/session/AccountSessionContext";
import { Button } from "@editor/ui/Button";

/** For an account whose password was set by somebody else. The app opens once it is replaced. */
export function NewPasswordScreen({ account }: { account: Account }) {
  const { t } = useTranslation();
  const { reopen, signOut } = useAccountSession();
  const { busy, error, run } = useAction((failure) =>
    describeError(failure, t),
  );
  return (
    <EntryLayout
      title={t("accounts.newPassword.title", "Choose your own password")}
      intro={t(
        "accounts.newPassword.intro",
        "{{name}}, the password you signed in with was set for you. Replace it with one that only you know.",
        { name: account.displayName || account.username },
      )}
    >
      <ChangePasswordForm
        fullWidth
        submitLabel={t("accounts.newPassword.submit", "Save and continue")}
        onChanged={async () => {
          await run(reopen);
        }}
      />
      <ErrorNote>{error}</ErrorNote>
      <Button
        variant="quiet"
        accent="neutral"
        loading={busy}
        onClick={() => void run(signOut)}
      >
        {t("accounts.newPassword.signOut", "Sign out instead")}
      </Button>
    </EntryLayout>
  );
}
