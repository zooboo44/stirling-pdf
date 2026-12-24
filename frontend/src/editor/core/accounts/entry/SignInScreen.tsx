import { useEffect, useRef, useState, type FormEvent } from "react";
import { useTranslation } from "react-i18next";
import { useLocation } from "react-router-dom";
import { describeError } from "@editor/accounts/api/errors";
import type { AccountsStatus } from "@editor/accounts/api/types";
import { ErrorNote } from "@editor/accounts/components/ErrorNote";
import { PasswordInput } from "@editor/accounts/components/PasswordInput";
import { useAction } from "@editor/accounts/components/useAction";
import { EntryLayout } from "@editor/accounts/entry/EntryLayout";
import { useAccountSession } from "@editor/accounts/session/AccountSessionContext";
import { backendUrl } from "@editor/accounts/session/backendUrl";
import {
  isSignInRoute,
  rememberReturnPath,
  safeReturnPath,
} from "@editor/accounts/session/returnPath";
import { ProviderMark } from "@editor/auth/ui/ProviderMark";
import { Banner } from "@editor/ui/Banner";
import { Button } from "@editor/ui/Button";
import { FormField } from "@editor/ui/FormField";
import { Input } from "@editor/ui/Input";
import { SectionDivider } from "@editor/ui/SectionDivider";

export function SignInScreen({ status }: { status: AccountsStatus }) {
  const { t } = useTranslation();
  const { expired } = useAccountSession();
  const location = useLocation();
  const onSignInRoute = isSignInRoute(location.pathname);
  const query = new URLSearchParams(location.search);
  const providerFailed = onSignInRoute && query.has("error");

  const keepPlace = () =>
    rememberReturnPath(
      onSignInRoute
        ? (safeReturnPath(query.get("from")) ?? "/")
        : `${location.pathname}${location.search}${location.hash}`,
    );

  return (
    <EntryLayout title={t("accounts.signIn.title", "Sign in")}>
      {expired && (
        <Banner
          tone="info"
          description={t(
            "accounts.signIn.expired",
            "Your session ended. Sign in to pick up where you left off.",
          )}
        />
      )}
      {providerFailed && (
        <ErrorNote>
          {t(
            "accounts.signIn.providerFailed",
            "The provider did not sign you in. Try again, or ask an administrator whether your account is set up.",
          )}
        </ErrorNote>
      )}
      {status.passwordSignIn && <PasswordForm />}
      {status.passwordSignIn && status.providers.length > 0 && (
        <SectionDivider spacing={0} />
      )}
      {status.providers.length > 0 && (
        <ul className="accounts-entry__providers">
          {status.providers.map((provider) => (
            <li key={provider.id}>
              <Button
                as="a"
                href={backendUrl(
                  `/oauth2/authorization/${encodeURIComponent(provider.id)}`,
                )}
                onClick={keepPlace}
                variant="secondary"
                accent="neutral"
                size="lg"
                fullWidth
                leftSection={
                  <ProviderMark file={`${provider.id.toLowerCase()}.svg`} />
                }
              >
                {t(
                  "accounts.signIn.withProvider",
                  "Continue with {{provider}}",
                  { provider: provider.label },
                )}
              </Button>
            </li>
          ))}
        </ul>
      )}
      {!status.passwordSignIn && status.providers.length === 0 && (
        <ErrorNote>
          {t(
            "accounts.signIn.noMethods",
            "This server has every way of signing in turned off. Its administrator can turn one on in the server settings.",
          )}
        </ErrorNote>
      )}
    </EntryLayout>
  );
}

function PasswordForm() {
  const { t } = useTranslation();
  const { signIn } = useAccountSession();
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const usernameRef = useRef<HTMLInputElement>(null);
  const passwordRef = useRef<HTMLInputElement>(null);
  const { busy, error, run } = useAction((failure) =>
    describeError(failure, t, {
      sign_in_failed: t(
        "accounts.signIn.rejected",
        "Those details did not work. Check the username and password. After several tries, wait a few minutes before the next one.",
      ),
      csrf_token_invalid: t(
        "accounts.signIn.stalePage",
        "This page has been open too long. Reload it and sign in again.",
      ),
    }),
  );

  useEffect(() => usernameRef.current?.focus(), []);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (busy || !username.trim() || !password) return;
    if (await run(() => signIn(username.trim(), password))) return;
    setPassword("");
    passwordRef.current?.focus();
  };

  return (
    <form
      className="accounts-form"
      onSubmit={(event) => void submit(event)}
      noValidate
    >
      <FormField label={t("accounts.fields.username", "Username")}>
        <Input
          ref={usernameRef}
          name="username"
          autoComplete="username"
          autoCapitalize="none"
          spellCheck={false}
          value={username}
          onChange={(event) => setUsername(event.target.value)}
        />
      </FormField>
      <FormField label={t("accounts.fields.password", "Password")}>
        <PasswordInput
          ref={passwordRef}
          name="password"
          autoComplete="current-password"
          value={password}
          onChange={(event) => setPassword(event.target.value)}
        />
      </FormField>
      <ErrorNote>{error}</ErrorNote>
      <Button
        type="submit"
        size="lg"
        fullWidth
        loading={busy}
        disabled={!username.trim() || !password}
      >
        {t("accounts.signIn.submit", "Sign in")}
      </Button>
    </form>
  );
}
