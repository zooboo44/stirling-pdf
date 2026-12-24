package stirling.software.accounts.web;

import java.io.IOException;
import java.util.Optional;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountAuthentication;
import stirling.software.accounts.core.AccountPrincipal;
import stirling.software.accounts.core.AccountRepository;

/**
 * Re-reads the account behind a session on every request, so disabling an account, changing its
 * role or replacing its password takes effect at once. Not a bean, for the reason given on {@code
 * ApiKeyAuthenticationFilter}.
 */
@RequiredArgsConstructor
class SessionAccountFilter extends OncePerRequestFilter {

    private final AccountRepository accounts;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication stored = SecurityContextHolder.getContext().getAuthentication();
        if (stored != null) {
            Optional<AccountPrincipal> current = refresh(stored);
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            current.map(AccountAuthentication::new).ifPresent(context::setAuthentication);
            SecurityContextHolder.setContext(context);
            if (current.isEmpty()) {
                invalidateSession(request);
            }
        }
        chain.doFilter(request, response);
    }

    private Optional<AccountPrincipal> refresh(Authentication stored) {
        if (!(stored instanceof AccountAuthentication authentication)) {
            return Optional.empty();
        }
        AccountPrincipal principal = authentication.getPrincipal();
        return accounts.findById(principal.accountId())
                .filter(Account::isEnabled)
                .filter(account -> account.getSessionVersion() == principal.sessionVersion())
                .map(account -> AccountPrincipal.forSession(account, principal.firstSession()));
    }

    private static void invalidateSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }
}
