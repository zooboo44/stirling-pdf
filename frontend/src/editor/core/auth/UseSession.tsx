import { useMemo } from "react";
import type { Account } from "@editor/accounts/api/types";
import { useAccountSession } from "@editor/accounts/session/AccountSessionContext";

export interface AuthContextType {
  session: Account | null;
  user: { id?: string; email?: string; [key: string]: unknown } | null;
  /**
   * Human-readable name to show in the UI for the current session.
   * Null when signed out or when sign-in is off.
   */
  displayName: string | null;
  /**
   * Always false: there are no guest accounts. Consumers gate account-only
   * actions on it.
   */
  isAnonymous: boolean;
  loading: boolean;
  error: Error | null;
  signOut: () => Promise<void>;
  refreshSession: () => Promise<void>;
  /**
   * Session-level permission flags. Undefined when nobody is signed in or the
   * session does not carry the flag — consumers must treat undefined as "not
   * granted" and fall back to app-config gates.
   */
  isAdmin?: boolean;
}

/** The account session as the rest of the app reads it. Signed out when sign-in is off. */
export function useAuth(): AuthContextType {
  const { state, account, error, signOut, refresh } = useAccountSession();
  return useMemo(
    () => ({
      session: account,
      user: account
        ? {
            id: account.id,
            username: account.username,
            email: account.email ?? undefined,
          }
        : null,
      displayName: account ? account.displayName || account.username : null,
      isAnonymous: false,
      loading: state === "loading",
      error,
      signOut,
      refreshSession: refresh,
      isAdmin: account ? account.role === "ADMIN" : undefined,
    }),
    [account, error, refresh, signOut, state],
  );
}
