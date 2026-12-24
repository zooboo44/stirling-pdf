import { useMemo } from "react";
import type { Account } from "@editor/accounts/api/types";
import { useAccountSession } from "@editor/accounts/session/AccountSessionContext";

export interface AuthContextType {
  session: Account | null;
  user: { id?: string; email?: string; [key: string]: unknown } | null;
  /**
   * Human-readable name to show in the UI for the current session.
   * - A real identity (username/email/full_name) when the user is signed in.
   * - A layer-specific placeholder (e.g. "Guest" in SaaS, "User" in
   *   proprietary) for anonymous sessions.
   * - null only when there is no user object at all (signed out, or sign-in
   *   is off) - consumers can fall back to whatever makes sense there.
   *
   * Each layer derives this from its own native user shape - consumers
   * should treat the resulting string as opaque display text.
   */
  displayName: string | null;
  /**
   * Whether the current session is an anonymous / guest one. Each layer
   * derives this from its own native user shape (Supabase `is_anonymous` in
   * SaaS, the Spring anonymous flag in proprietary). Always `false` here:
   * there are no guest accounts. Consumers use it to gate account-only
   * actions (cloud folders, MCP) without reaching into a layer-specific user.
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
  portalAccess?: boolean;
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
