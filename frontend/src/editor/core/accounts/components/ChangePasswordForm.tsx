import { useState, type FormEvent } from "react";
import { useTranslation } from "react-i18next";
import { accountsClient } from "@editor/accounts/api/accountsClient";
import { describeError } from "@editor/accounts/api/errors";
import { ErrorNote } from "@editor/accounts/components/ErrorNote";
import { PasswordInput } from "@editor/accounts/components/PasswordInput";
import { useAction } from "@editor/accounts/components/useAction";
import {
  passwordHint,
  passwordProblem,
  repeatProblem,
} from "@editor/accounts/passwordRules";
import { Button } from "@editor/ui/Button";
import { FormField } from "@editor/ui/FormField";
import "@editor/accounts/accounts.css";

export function ChangePasswordForm({
  submitLabel,
  fullWidth = false,
  onChanged,
}: {
  submitLabel: string;
  fullWidth?: boolean;
  onChanged: () => void | Promise<void>;
}) {
  const { t } = useTranslation();
  const [current, setCurrent] = useState("");
  const [next, setNext] = useState("");
  const [repeat, setRepeat] = useState("");
  const [checked, setChecked] = useState(false);
  const { busy, error, run } = useAction((failure) =>
    describeError(failure, t, {
      current_password_wrong: t(
        "accounts.password.wrongCurrent",
        "That is not your current password.",
      ),
    }),
  );

  const reused = current !== "" && current === next;
  const problems = {
    current: current
      ? null
      : t("accounts.fields.required", "Fill this in to continue."),
    next: reused
      ? t(
          "accounts.password.unchanged",
          "Choose a password you are not using now.",
        )
      : passwordProblem(next, t),
    repeat: repeatProblem(next, repeat, t),
  };
  const shown = checked ? problems : null;

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (busy) return;
    setChecked(true);
    if (Object.values(problems).some(Boolean)) return;
    const done = await run(() => accountsClient.changePassword(current, next));
    if (!done) return;
    setCurrent("");
    setNext("");
    setRepeat("");
    setChecked(false);
    await onChanged();
  };

  return (
    <form
      className="accounts-form"
      onSubmit={(event) => void submit(event)}
      noValidate
    >
      <FormField
        label={t("accounts.password.current", "Current password")}
        error={shown?.current}
      >
        <PasswordInput
          name="current-password"
          autoComplete="current-password"
          value={current}
          onChange={(event) => setCurrent(event.target.value)}
        />
      </FormField>
      <FormField
        label={t("accounts.password.next", "New password")}
        helperText={passwordHint(t)}
        error={shown?.next}
      >
        <PasswordInput
          name="new-password"
          autoComplete="new-password"
          value={next}
          onChange={(event) => setNext(event.target.value)}
        />
      </FormField>
      <FormField
        label={t("accounts.password.repeatNext", "Repeat new password")}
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
      <div>
        <Button
          type="submit"
          size={fullWidth ? "lg" : "md"}
          fullWidth={fullWidth}
          loading={busy}
        >
          {submitLabel}
        </Button>
      </div>
    </form>
  );
}
