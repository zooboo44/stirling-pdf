import type { ReactNode } from "react";
import { MantineProvider } from "@mantine/core";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import type { Account } from "@editor/accounts/api/types";
import {
  AccountSessionContext,
  type AccountSession,
} from "@editor/accounts/session/AccountSessionContext";

function noRetryClient() {
  return new QueryClient({
    defaultOptions: { queries: { retry: false, gcTime: Infinity } },
  });
}

export function TestShell({
  children,
  path = "/",
}: {
  children: ReactNode;
  path?: string;
}) {
  return (
    <QueryClientProvider client={noRetryClient()}>
      <MantineProvider env="test">
        <MemoryRouter initialEntries={[path]}>{children}</MemoryRouter>
      </MantineProvider>
    </QueryClientProvider>
  );
}

export function sessionOf(
  account: Account | null,
  changes: Partial<AccountSession> = {},
): AccountSession {
  const nothing = async () => {};
  return {
    state: account ? "signedIn" : "signedOut",
    account,
    expectsSignIn: true,
    expired: false,
    error: null,
    signIn: nothing,
    signOut: nothing,
    refresh: nothing,
    reopen: nothing,
    ...changes,
  };
}

/** Renders one screen as `session` sees it, without the provider's own requests. */
export function renderAs(
  session: AccountSession,
  children: ReactNode,
  path?: string,
) {
  return render(
    <TestShell path={path}>
      <AccountSessionContext.Provider value={session}>
        {children}
      </AccountSessionContext.Provider>
    </TestShell>,
  );
}
