import { useEffect } from "react";
import { useAuth } from "@editor/auth/UseSession";
import { useQuickNavHost } from "@editor/contexts/QuickNavHostContext";
import { useAccountIdentity } from "@editor/hooks/useAccountIdentity";

/** Publishes resolved account fields from the mounted view into the root cache. */
export function useSyncQuickNavAccount(): void {
  const updateAccount = useQuickNavHost()?.updateAccount;
  const { user, loading: authLoading } = useAuth();
  const {
    displayName,
    profilePictureUrl,
    loading: identityLoading,
  } = useAccountIdentity();
  const accountId = user?.id ?? null;

  useEffect(() => {
    if (authLoading) return;
    updateAccount?.({
      accountId,
      identity: identityLoading
        ? undefined
        : { displayName, profilePictureUrl },
    });
  }, [
    updateAccount,
    accountId,
    authLoading,
    identityLoading,
    displayName,
    profilePictureUrl,
  ]);
}
