package stirling.software.accounts.keys;

import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;

import jakarta.servlet.Filter;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.ConditionalOnLogin;

/** What the security configuration needs to accept API keys. */
@Component
@ConditionalOnLogin
@RequiredArgsConstructor
public class ApiKeyAuthentication {

    private final ApiKeyService apiKeys;
    private final LoopbackCredentials loopbackCredentials;

    /** Matches a request that presents a key, valid or not. */
    public RequestMatcher requestMatcher() {
        return request -> request.getHeader(ApiKeyAuthenticationFilter.HEADER) != null;
    }

    public Filter newFilter(AuthenticationEntryPoint unauthorized) {
        return new ApiKeyAuthenticationFilter(apiKeys, loopbackCredentials, unauthorized);
    }
}
