import { Fragment, useEffect, useState, type ReactNode } from "react";
import { useQuery } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import { useLocation, useNavigate, type Location } from "react-router-dom";
import { accountsClient } from "@editor/accounts/api/accountsClient";
import { QueryNote } from "@editor/accounts/components/QueryNote";
import { EntryLayout, EntryLoading } from "@editor/accounts/entry/EntryLayout";
import { NewPasswordScreen } from "@editor/accounts/entry/NewPasswordScreen";
import { SetupScreen } from "@editor/accounts/entry/SetupScreen";
import { SignInScreen } from "@editor/accounts/entry/SignInScreen";
import { useAccountSession } from "@editor/accounts/session/AccountSessionContext";
import {
  forgetReturnPath,
  isSignInRoute,
  rememberedReturnPath,
  safeReturnPath,
} from "@editor/accounts/session/returnPath";
import { qk } from "@editor/query/keys";

/**
 * Stands between the app and anyone who is not signed in, on a server with sign-in turned on.
 * The screens replace the app at whatever URL it was opened, so signing in lands back there.
 *
 * This is presentation only: the server decides what an unauthenticated request may read.
 */
export function AccountGate({ children }: { children: ReactNode }) {
  const { state, account, error, expectsSignIn, refresh } = useAccountSession();
  const { pathname } = useLocation();

  if (state === "open") return <>{children}</>;
  if (state === "unknown") {
    // Holding every start-up back for this answer would slow down servers without sign-in, so
    // wait only where the sign-in screen is the likely outcome.
    return expectsSignIn || isSignInRoute(pathname) ? (
      <EntryLoading />
    ) : (
      <>{children}</>
    );
  }
  if (state === "loading") return <EntryLoading />;
  if (state === "failed") {
    return (
      <EntryProblem error={error} onRetry={() => void refresh().catch(noop)} />
    );
  }
  if (!account) return <SignedOut />;
  if (account.mustChangePassword)
    return <NewPasswordScreen account={account} />;
  // Keyed, so nothing one person had open is still mounted for the next.
  return <SignedIn key={account.id}>{children}</SignedIn>;
}

function noop() {}

function SignedOut() {
  const { data, error, refetch } = useQuery({
    queryKey: qk.accountStatus(),
    queryFn: accountsClient.status,
    staleTime: 0,
  });
  if (data) {
    return data.setupRequired ? (
      <SetupScreen onAlreadyDone={() => void refetch()} />
    ) : (
      <SignInScreen status={data} />
    );
  }
  if (error) {
    return <EntryProblem error={error} onRetry={() => void refetch()} />;
  }
  return <EntryLoading />;
}

function EntryProblem({
  error,
  onRetry,
}: {
  error: unknown;
  onRetry: () => void;
}) {
  const { t } = useTranslation();
  return (
    <EntryLayout
      title={t("accounts.entry.problem", "Sign-in is not available right now")}
    >
      <QueryNote error={error} onRetry={onRetry} />
    </EntryLayout>
  );
}

/** Where a person who just signed in was headed, or null to stay on this page. */
function destination({ pathname, search }: Location): string | null {
  const remembered = rememberedReturnPath();
  if (isSignInRoute(pathname)) {
    const from = new URLSearchParams(search).get("from");
    return remembered ?? safeReturnPath(from) ?? "/";
  }
  // A provider sends the browser back to the start page. Any other URL was opened on purpose.
  return pathname === "/" ? remembered : null;
}

function SignedIn({ children }: { children: ReactNode }) {
  const location = useLocation();
  const navigate = useNavigate();
  const onSignInRoute = isSignInRoute(location.pathname);
  // Fixed at mount: the effect below clears the stored path, and it may run more than once.
  const [target] = useState(() => destination(location));

  useEffect(() => {
    forgetReturnPath();
    if (target) void navigate(target, { replace: true });
  }, [navigate, target]);

  useEffect(() => {
    if (onSignInRoute && !target) void navigate("/", { replace: true });
  }, [navigate, onSignInRoute, target]);

  return onSignInRoute ? <EntryLoading /> : <Fragment>{children}</Fragment>;
}
