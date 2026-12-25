package stirling.software.accounts.core;

import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * The account behind the current request. Bound to the request thread: work handed to another
 * thread must read what it needs first.
 */
@Component
@ConditionalOnLogin
@RequiredArgsConstructor
public class CurrentAccount {

    private final AccountRepository accounts;

    /** Empty for an anonymous request and outside a request. */
    public Optional<AccountPrincipal> principal() {
        return SecurityContextHolder.getContext().getAuthentication()
                        instanceof AccountAuthentication authentication
                ? Optional.of(authentication.getPrincipal())
                : Optional.empty();
    }

    /**
     * @throws AccountProblem 404 if no account is behind the request
     */
    public UUID requireId() {
        return principal().map(AccountPrincipal::accountId).orElseThrow(AccountProblem::notFound);
    }

    /**
     * Reads the account from the database.
     *
     * @throws AccountProblem 404 if no account is behind the request
     */
    public Account require() {
        return accounts.findById(requireId()).orElseThrow(AccountProblem::notFound);
    }

    /**
     * For changes that would let whoever holds a leaked key keep access after it is revoked.
     *
     * @throws AccountProblem 403 if the request was signed in by an API key
     */
    public void requireSession() {
        if (principal().filter(who -> who.via() == AccountPrincipal.Via.SESSION).isEmpty()) {
            throw new AccountProblem(
                    HttpStatus.FORBIDDEN,
                    "session_required",
                    "An API key cannot do this; sign in instead.");
        }
    }

    public boolean isAdmin() {
        return principal()
                .filter(principal -> principal.via() != AccountPrincipal.Via.LOOPBACK)
                .filter(principal -> principal.role() == AccountRole.ADMIN)
                .isPresent();
    }
}
