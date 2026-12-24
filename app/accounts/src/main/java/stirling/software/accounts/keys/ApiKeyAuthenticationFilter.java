package stirling.software.accounts.keys;

import java.io.IOException;
import java.util.Optional;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.AccountAuthentication;
import stirling.software.accounts.core.AccountPrincipal;

/**
 * Signs a request in by its {@value #HEADER} header, or answers 401. Created by {@link
 * ApiKeyAuthentication} rather than as a bean: the servlet container would also run a filter bean
 * outside the security chain.
 */
@RequiredArgsConstructor
class ApiKeyAuthenticationFilter extends OncePerRequestFilter {

    static final String HEADER = "X-API-KEY";

    private final ApiKeyService apiKeys;
    private final LoopbackCredentials loopbackCredentials;
    private final AuthenticationEntryPoint unauthorized;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<AccountPrincipal> principal = authenticate(request);
        if (principal.isEmpty()) {
            unauthorized.commence(
                    request, response, new BadCredentialsException("API key not accepted"));
            return;
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new AccountAuthentication(principal.get()));
        SecurityContextHolder.setContext(context);
        chain.doFilter(request, response);
    }

    /** No session carries the sign-in over to the dispatch that finishes an async response. */
    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    private Optional<AccountPrincipal> authenticate(HttpServletRequest request) {
        String secret = request.getHeader(HEADER);
        if (secret == null || secret.isBlank()) {
            return Optional.empty();
        }
        if (secret.startsWith(LoopbackCredentials.PREFIX)) {
            return LoopbackAddress.isSourceOf(request)
                    ? loopbackCredentials.authenticate(secret)
                    : Optional.empty();
        }
        return apiKeys.authenticate(secret);
    }
}
