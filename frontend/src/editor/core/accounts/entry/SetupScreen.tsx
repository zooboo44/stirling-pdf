import { useState, type FormEvent } from "react";
import { useTranslation } from "react-i18next";
import { accountsClient } from "@editor/accounts/api/accountsClient";
import { describeError, problemCode } from "@editor/accounts/api/errors";
import { ErrorNote } from "@editor/accounts/components/ErrorNote";
import { PasswordInput } from "@editor/accounts/components/PasswordInput";
import { useAction } from "@editor/accounts/components/useAction";
import { EntryLayout } from "@editor/accounts/entry/EntryLayout";
import {
  passwordHint,
  passwordProblem,
  repeatProblem,
} from "@editor/accounts/passwordRules";
import { useAccountSession } from "@editor/accounts/session/AccountSessionContext";
import { Button } from "@editor/ui/Button";
import { FormField } from "@editor/ui/FormField";
import { Input } from "@editor/ui/Input";

/** Creates the first administrator on a server that has no accounts yet. */
export function SetupScreen({
  onAlreadyDone,
}: {
  /** Somebody else finished setup first, so there is nothing left to do here. */
  onAlreadyDone: () => void;
}) {
  const { t } = useTranslation();
  const { signIn } = useAccountSession();
  const [code, setCode] = useState("");
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [repeat, setRepeat] = useState("");
  const [checked, setChecked] = useState(false);
  const { busy, error, run } = useAction((failure) =>
    describeError(failure, t, {
      setup_code_wrong: t(
        "accounts.setup.wrongCode",
        "That is not the current setup code. The server prints a new one each time it starts.",
      ),
    }),
  );

  const missing = t("accounts.fields.required", "Fill this in to continue.");
  const problems = {
    code: code.trim() ? null : missing,
    username: username.trim() ? null : missing,
    password: passwordProblem(password, t),
    repeat: repeatProblem(password, repeat, t),
  };
  const shown = checked ? problems : null;

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (busy) return;
    setChecked(true);
    if (Object.values(problems).some(Boolean)) return;
    let closed = false;
    const done = await run(async () => {
      try {
        await accountsClient.setUp({
          code: code.trim(),
          username: username.trim(),
          password,
        });
      } catch (failure) {
        closed = problemCode(failure) === "setup_closed";
        throw failure;
      }
      await signIn(username.trim(), password);
    });
    if (!done && closed) onAlreadyDone();
  };

  return (
    <EntryLayout
      title={t("accounts.setup.title", "Set up this server")}
      intro={t(
        "accounts.setup.intro",
        "Nobody has an account here yet. Create the first administrator; you can add everyone else afterwards.",
      )}
    >
      <form
        className="accounts-form"
        onSubmit={(event) => void submit(event)}
        noValidate
      >
        <FormField
          label={t("accounts.setup.code", "Setup code")}
          helperText={t(
            "accounts.setup.codeHelp",
            "Printed in the server log when it started. It shows that you run this server.",
          )}
          error={shown?.code}
        >
          <Input
            name="setup-code"
            autoComplete="off"
            autoCapitalize="none"
            spellCheck={false}
            value={code}
            onChange={(event) => setCode(event.target.value)}
          />
        </FormField>
        <FormField
          label={t("accounts.fields.username", "Username")}
          error={shown?.username}
        >
          <Input
            name="username"
            autoComplete="username"
            autoCapitalize="none"
            spellCheck={false}
            value={username}
            onChange={(event) => setUsername(event.target.value)}
          />
        </FormField>
        <FormField
          label={t("accounts.fields.password", "Password")}
          helperText={passwordHint(t)}
          error={shown?.password}
        >
          <PasswordInput
            name="new-password"
            autoComplete="new-password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
          />
        </FormField>
        <FormField
          label={t("accounts.fields.repeatPassword", "Repeat password")}
          error={shown?.repeat}
        >
          <PasswordInput
            name="repeat-password"
            autoComplete="new-password"
            value={repeat}
            onChange={(event) => setRepeat(event.target.value)}
          />
        </FormField>
        <ErrorNote>{error}</ErrorNote>
        <Button type="submit" size="lg" fullWidth loading={busy}>
          {t("accounts.setup.submit", "Create administrator")}
        </Button>
      </form>
    </EntryLayout>
  );
}
