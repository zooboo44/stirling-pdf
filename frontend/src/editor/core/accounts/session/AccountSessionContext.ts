import { createContext, useContext } from "react";
import type { Account } from "@editor/accounts/api/types";

/**
 * - `open`: sign-in is off, or the server cannot be reached to say; the app runs without a session.
 * - `unknown`: the server has not said yet whether sign-in is on.
 * - `loading`: sign-in is on and the session is being looked up.
 * - `failed`: sign-in is on and the lookup failed.
 */
export type SessionState =
  | "open"
  | "unknown"
  | "loading"
  | "failed"
  | "signedOut"
  | "signedIn";

export interface AccountSession {
  state: SessionState;
  /** Set only while `state` is `signedIn`. */
  account: Account | null;
  /** In `unknown`: this browser last saw the server with sign-in on. */
  expectsSignIn: boolean;
  /** In `signedOut`: a session ended on its own while the app was open. */
  expired: boolean;
  error: Error | null;
  signIn: (username: string, password: string) => Promise<void>;
  signOut: () => Promise<void>;
  /** Looks the session up again; resolves once the answer is in the context. */
  refresh: () => Promise<void>;
  /** As `refresh`, for when the account may now see more: also drops every other cached answer. */
  reopen: () => Promise<void>;
}

const OPEN_SESSION: AccountSession = {
  state: "open",
  account: null,
  expectsSignIn: false,
  expired: false,
  error: null,
  signIn: async () => {},
  signOut: async () => {},
  refresh: async () => {},
  reopen: async () => {},
};

/** The default is an app without accounts, so consumers work outside the provider. */
export const AccountSessionContext =
  createContext<AccountSession>(OPEN_SESSION);

export function useAccountSession(): AccountSession {
  return useContext(AccountSessionContext);
}
