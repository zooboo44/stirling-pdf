import type { TFunction } from "i18next";

/** Must match the server's rule in the accounts module. */
export const PASSWORD_MIN = 12;
export const PASSWORD_MAX = 128;

export function passwordHint(t: TFunction): string {
  return t(
    "accounts.password.hint",
    "Use {{min}} characters or more. A few unrelated words work well.",
    { min: PASSWORD_MIN },
  );
}

/** Why the server would reject this password, or null when it is long enough. */
export function passwordProblem(password: string, t: TFunction): string | null {
  if (password.length < PASSWORD_MIN) {
    return t(
      "accounts.password.tooShort",
      "This password needs at least {{min}} characters.",
      { min: PASSWORD_MIN },
    );
  }
  if (password.length > PASSWORD_MAX) {
    return t(
      "accounts.password.tooLong",
      "This password can have at most {{max}} characters.",
      { max: PASSWORD_MAX },
    );
  }
  return null;
}

export function repeatProblem(
  password: string,
  repeat: string,
  t: TFunction,
): string | null {
  return password === repeat
    ? null
    : t("accounts.password.mismatch", "The two passwords are different.");
}
