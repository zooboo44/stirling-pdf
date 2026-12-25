package stirling.software.accounts.core;

import java.io.Serializable;
import java.security.Principal;
import java.util.UUID;

import stirling.software.common.service.UserServiceInterface;

/**
 * Who is making the current request.
 *
 * @param accountId null for the application's own background calls, which belong to no account
 * @param sessionVersion the {@link Account#getSessionVersion()} the session was opened with
 * @param firstSession whether the session was opened by the account's first sign-in
 */
public record AccountPrincipal(
        UUID accountId,
        String username,
        AccountRole role,
        Via via,
        int sessionVersion,
        boolean mustChangePassword,
        boolean firstSession)
        implements Principal, Serializable {

    public enum Via {
        SESSION,
        API_KEY,
        LOOPBACK
    }

    public static AccountPrincipal forSession(Account account, boolean firstSession) {
        return new AccountPrincipal(
                account.getId(),
                account.getUsername(),
                account.getRole(),
                Via.SESSION,
                account.getSessionVersion(),
                account.isMustChangePassword(),
                firstSession);
    }

    public static AccountPrincipal forKey(Account account, Via via) {
        return new AccountPrincipal(
                account.getId(), account.getUsername(), account.getRole(), via, 0, false, false);
    }

    public static AccountPrincipal internal() {
        return new AccountPrincipal(
                null,
                UserServiceInterface.INTERNAL_USER,
                AccountRole.MEMBER,
                Via.LOOPBACK,
                0,
                false,
                false);
    }

    @Override
    public String getName() {
        return username;
    }
}
