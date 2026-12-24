import type { TFunction } from "i18next";

interface HttpFailure {
  response?: { status?: number; data?: unknown };
}

export function httpStatus(error: unknown): number | undefined {
  return (error as HttpFailure | null)?.response?.status;
}

/** The stable name the accounts module gives each refusal, such as `last_admin`. */
export function problemCode(error: unknown): string | null {
  const data = (error as HttpFailure | null)?.response?.data;
  if (!data || typeof data !== "object") return null;
  const { code } = data as { code?: unknown };
  return typeof code === "string" ? code : null;
}

/** The sentence the server sent with a rejected request, if it sent one. */
function serverReason(error: unknown): string | null {
  const data = (error as HttpFailure | null)?.response?.data;
  if (!data || typeof data !== "object") return null;
  const { detail, message } = data as { detail?: unknown; message?: unknown };
  const reason = [detail, message].find(
    (text) => typeof text === "string" && text.trim() !== "",
  );
  return (reason as string | undefined) ?? null;
}

/**
 * What to tell the user about a failed request. `known` supplies translated wording for the
 * problem codes the caller expects, or for a whole status ("413"); the server's own English reason
 * for a 4xx comes next.
 */
export function describeError(
  error: unknown,
  t: TFunction,
  known: Partial<Record<string, string>> = {},
): string {
  const status = httpStatus(error);
  if (status === undefined) {
    return t(
      "accounts.errors.unreachable",
      "The server did not answer. Check your connection and try again.",
    );
  }
  const explained = known[problemCode(error) ?? ""] ?? known[String(status)];
  if (explained) return explained;
  if (status === 401) {
    return t(
      "accounts.errors.signedOut",
      "Your session has ended. Sign in again to continue.",
    );
  }
  if (status < 500) {
    const reason = serverReason(error);
    if (reason) return reason;
  }
  if (status === 403) {
    return t(
      "accounts.errors.notAllowed",
      "Your account is not allowed to do that.",
    );
  }
  return t(
    "accounts.errors.unexpected",
    "That did not work. Try again in a moment.",
  );
}
