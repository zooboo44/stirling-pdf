import type { TFunction } from "i18next";

/** Explains the code the server puts in `/login?error=` after refusing a provider sign-in. */
export function providerFailure(code: string | null, t: TFunction): string {
  switch (code) {
    case "access_denied":
      return t(
        "accounts.signIn.failure.denied",
        "The sign-in was cancelled, or the provider did not allow it.",
      );
    case "account_disabled":
      return t(
        "accounts.signIn.failure.disabled",
        "Your account here is turned off. Ask an administrator to turn it back on.",
      );
    case "email_unverified":
      return t(
        "accounts.signIn.failure.unverified",
        "The provider has not verified your email address. Verify it there, then try again.",
      );
    case "provider_unavailable":
      return t(
        "accounts.signIn.failure.unavailable",
        "This server cannot reach the provider right now. Try again in a minute.",
      );
    case "registration_blocked":
      return t(
        "accounts.signIn.failure.noAccount",
        "You do not have an account here yet. Ask an administrator to connect one to this provider.",
      );
    case "sign_in_expired":
      return t(
        "accounts.signIn.failure.expired",
        "That sign-in took too long or was already used. Start again.",
      );
    case "username_taken":
      return t(
        "accounts.signIn.failure.taken",
        "An account here already uses your name. If it is yours, ask an administrator to connect it to this provider.",
      );
    case "username_invalid":
    case "username_missing":
    case "username_reserved":
      return t(
        "accounts.signIn.failure.name",
        "The provider did not send a username this server can use. Ask an administrator for help.",
      );
    default:
      return t(
        "accounts.signIn.providerFailed",
        "The provider did not sign you in. Try again, or ask an administrator whether your account is set up.",
      );
  }
}
