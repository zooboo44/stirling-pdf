import {
  useCallback,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { accountsClient } from "@editor/accounts/api/accountsClient";
import type { Account } from "@editor/accounts/api/types";
import {
  AccountSessionContext,
  type AccountSession,
  type SessionState,
} from "@editor/accounts/session/AccountSessionContext";
import { onUnauthorized } from "@editor/accounts/session/unauthorized";
import { useAppConfig } from "@editor/contexts/AppConfigContext";
import { qk } from "@editor/query/keys";

const HINT_KEY = "accounts.signInRequired";

function readHint(): boolean {
  try {
    return window.localStorage.getItem(HINT_KEY) === "true";
  } catch {
    return false;
  }
}

function writeHint(required: boolean): void {
  try {
    if (required) window.localStorage.setItem(HINT_KEY, "true");
    else window.localStorage.removeItem(HINT_KEY);
  } catch {
    // Without storage the app only loses the head start on the next load.
  }
}

/** Read by the provider and the entry screens themselves, so they outlive a change of person. */
const KEPT_QUERIES = new Set<unknown>([
  qk.accountSession()[1],
  qk.accountStatus()[1],
  qk.appConfig()[1],
]);

type SignInMode = "on" | "off" | "unknown";

/**
 * Whether the server wants people to sign in.
 *
 * AppConfigContext answers "login is on" for itself in three cases that are not the server's
 * answer: on /login, where it does not ask; after a 401; and when the server is unreachable. The
 * first is settled by asking, the second means sign-in is on, and the third leaves the app usable
 * for the tools that need no server.
 */
function useSignInMode(): SignInMode {
  const { config, configFromServer, loading, error, refetch } = useAppConfig();
  const queryClient = useQueryClient();
  const [askedHere, setAskedHere] = useState(false);
  const asked =
    askedHere || queryClient.getQueryData(qk.appConfig()) !== undefined;
  const claimsLogin = config?.enableLogin === true;
  const mustAsk =
    claimsLogin && !configFromServer && !loading && !error && !asked;

  useEffect(() => {
    if (!mustAsk) return;
    let current = true;
    refetch()
      .catch(() => {})
      .finally(() => {
        if (current) setAskedHere(true);
      });
    return () => {
      current = false;
    };
  }, [mustAsk, refetch]);

  if (!config) return "unknown";
  if (!claimsLogin) return "off";
  if (configFromServer) return "on";
  if (error) return "off";
  return asked ? "on" : "unknown";
}

function sessionState(
  mode: SignInMode,
  account: Account | null | undefined,
  failed: boolean,
): SessionState {
  if (mode === "off") return "open";
  if (mode === "unknown") return "unknown";
  if (account) return "signedIn";
  if (account === null) return "signedOut";
  return failed ? "failed" : "loading";
}

/** Owns who is signed in. Sits above the gate, so it holds no router state. */
export function AccountSessionProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const { refetch: refetchConfig } = useAppConfig();
  const mode = useSignInMode();
  const [expectsSignIn] = useState(readHint);
  const [expired, setExpired] = useState(false);

  const { data: account, error } = useQuery({
    queryKey: qk.accountSession(),
    queryFn: accountsClient.currentAccount,
    enabled: mode === "on",
    staleTime: Infinity,
    gcTime: Infinity,
  });

  useEffect(() => {
    if (mode !== "unknown") writeHint(mode === "on");
  }, [mode]);

  const lookUp = useCallback(
    () =>
      queryClient.fetchQuery({
        queryKey: qk.accountSession(),
        queryFn: accountsClient.currentAccount,
        staleTime: 0,
      }),
    [queryClient],
  );

  /** Whatever was cached belonged to somebody else, or to nobody. */
  const dropCachedAnswers = useCallback(
    () =>
      queryClient.resetQueries({
        predicate: ({ queryKey }) => !KEPT_QUERIES.has(queryKey[1]),
      }),
    [queryClient],
  );

  // A 401 from one endpoint is not proof that the session ended, so ask before signing anyone out.
  useEffect(() => {
    if (mode !== "on") return;
    return onUnauthorized(() => {
      // Without a known account there is nothing to expire; the first look-up settles it.
      if (!queryClient.getQueryData(qk.accountSession())) return;
      lookUp()
        .then((found) => setExpired(found === null))
        .catch(() => {});
    });
  }, [mode, lookUp, queryClient]);

  const reopen = useCallback(async () => {
    // The config carries per-account answers, so it has to be in place before the app mounts.
    await refetchConfig().catch(() => {});
    // Before the look-up, which mounts the app: afterwards this would restart its first requests.
    void dropCachedAnswers();
    await lookUp();
  }, [dropCachedAnswers, lookUp, refetchConfig]);

  const signIn = useCallback(
    async (username: string, password: string) => {
      await accountsClient.signIn(username, password);
      setExpired(false);
      await reopen();
    },
    [reopen],
  );

  const signOut = useCallback(async () => {
    await accountsClient.signOut();
    queryClient.setQueryData(qk.accountSession(), null);
    void dropCachedAnswers();
  }, [dropCachedAnswers, queryClient]);

  const refresh = useCallback(async () => {
    await lookUp();
  }, [lookUp]);

  const value = useMemo<AccountSession>(() => {
    const state = sessionState(mode, account, error !== null);
    return {
      state,
      account: state === "signedIn" ? (account ?? null) : null,
      expectsSignIn,
      expired: state === "signedOut" && expired,
      error: state === "failed" ? error : null,
      signIn,
      signOut,
      refresh,
      reopen,
    };
  }, [
    mode,
    account,
    error,
    expectsSignIn,
    expired,
    signIn,
    signOut,
    refresh,
    reopen,
  ]);

  return (
    <AccountSessionContext.Provider value={value}>
      {children}
    </AccountSessionContext.Provider>
  );
}
