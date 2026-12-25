import { clearNotificationReadState } from "@editor/hooks/useNotifications";
import { suspendWorkbenchSession } from "@editor/services/workbenchSession";

type SignOutFn = () => Promise<void>;

interface AccountLogoutDeps {
  signOut: SignOutFn;
  redirectToLogin: () => void;
}

/**
 * Signs out and hands over to the sign-in page, leaving nothing of this
 * session behind for the next person at this browser.
 */
export function useAccountLogout() {
  return async ({
    signOut,
    redirectToLogin,
  }: AccountLogoutDeps): Promise<void> => {
    try {
      // The tab outlives the session; the next person to sign in here must not
      // inherit this workbench. Suspends writing too - signing out unmounts the
      // editor, and its flush would otherwise write the record straight back.
      suspendWorkbenchSession();
      // Same reason: the next person's own failures must not arrive pre-read.
      clearNotificationReadState();
      await signOut();
    } finally {
      redirectToLogin();
    }
  };
}
