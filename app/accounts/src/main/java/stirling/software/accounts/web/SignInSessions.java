package stirling.software.accounts.web;

import java.util.Map;

import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountAuthentication;
import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AccountEvents;
import stirling.software.accounts.core.AccountPrincipal;
import stirling.software.accounts.core.AccountService;
import stirling.software.accounts.core.ConditionalOnLogin;

/** Opens and closes the browser session, however the user proved who they are. */
@Component
@ConditionalOnLogin
@RequiredArgsConstructor
public class SignInSessions {

    private final SecurityContextRepository contextRepository;
    private final CsrfTokenRepository csrfTokenRepository;
    private final AccountService accounts;
    private final AccountEvents events;

    /**
     * Signs the account in on a new session and publishes the successful sign-in.
     *
     * @param account must be enabled; the caller checks
     * @param method recorded with the event, for example {@code password} or a provider id
     */
    public void open(
            Account account,
            String method,
            HttpServletRequest request,
            HttpServletResponse response) {
        boolean first = account.getLastSignInAt() == null;
        accounts.recordSignIn(account.getId());
        start(AccountPrincipal.forSession(account, first), request, response);
        events.succeeded(AccountEvent.SIGN_IN, account.getUsername(), Map.of("method", method));
    }

    /** Replaces the current session after a change that ended all of the account's sessions. */
    void renew(Account account, HttpServletRequest request, HttpServletResponse response) {
        start(AccountPrincipal.forSession(account, false), request, response);
    }

    void close(HttpServletRequest request, HttpServletResponse response) {
        String username = request.getRemoteUser();
        events.succeeded(AccountEvent.SIGN_OUT, username, Map.of());
        invalidate(request);
        SecurityContextHolder.clearContext();
        replaceCsrfToken(request, response);
    }

    // A new session rather than a new id for the old one, so nothing stored before sign-in, by
    // this user or whoever used the browser last, carries over.
    private void start(
            AccountPrincipal principal, HttpServletRequest request, HttpServletResponse response) {
        invalidate(request);
        request.getSession(true);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new AccountAuthentication(principal));
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
        replaceCsrfToken(request, response);
    }

    private static void invalidate(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    private void replaceCsrfToken(HttpServletRequest request, HttpServletResponse response) {
        CsrfToken token = csrfTokenRepository.generateToken(request);
        csrfTokenRepository.saveToken(token, request, response);
    }
}
