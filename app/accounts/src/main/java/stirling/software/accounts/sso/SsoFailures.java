package stirling.software.accounts.sso;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AccountEvents;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.common.model.ApplicationProperties;

/**
 * Publishes a failed sign-in and sends the browser back to the sign-in screen. The exception's own
 * text goes nowhere: it can quote claims or whatever the provider answered.
 */
@Slf4j
@Component
@ConditionalOnLogin
@RequiredArgsConstructor
class SsoFailures implements AuthenticationFailureHandler {

    private static final Pattern PLAIN_CODE = Pattern.compile("[a-zA-Z0-9_]{1,64}");

    private final SsoProviders providers;
    private final AccountEvents events;
    private final PublicAddress address;
    private final ApplicationProperties properties;

    @Override
    public void onAuthenticationFailure(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException exception) {
        // The filter that starts a sign-in wraps what went wrong.
        SsoRefusal refusal =
                exception.getCause() instanceof SsoRefusal cause
                        ? cause
                        : exception instanceof SsoRefusal direct ? direct : translate(exception);
        publish(providerIn(request), refusal);
        address.redirectToSignIn(request, response, refusal.getError());
    }

    static String printable(String text) {
        return text.replaceAll("\\p{Cntrl}", " ");
    }

    private void publish(String provider, SsoRefusal refusal) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("method", provider);
        details.put("reason", refusal.getError().code());
        details.putAll(refusal.getDetails());
        if (refusal.getError() == SsoError.SIGN_IN_FAILED) {
            log.warn("Sign-in through {} failed: {}", provider, refusal.getDetails().get("error"));
        }
        String account = refusal.getAccount();
        events.publish(
                account == null ? AccountEvent.ANONYMOUS : account,
                AccountEvent.SIGN_IN,
                account,
                AccountEvent.Outcome.FAILURE,
                details);
    }

    private SsoRefusal translate(AuthenticationException exception) {
        if (!(exception instanceof OAuth2AuthenticationException oauth)) {
            log.warn("Unexpected {} during sign-in", exception.getClass().getSimpleName());
            return new SsoRefusal(SsoError.SIGN_IN_FAILED);
        }
        OAuth2Error error = oauth.getError();
        String code = error.getErrorCode();
        boolean debug = Boolean.TRUE.equals(properties.getSecurity().getOauth2().getDebugLogging());
        if (debug && "invalid_id_token".equals(code) && error.getDescription() != null) {
            log.info("ID token refused: {}", printable(error.getDescription()));
        }
        return switch (code) {
            case OAuth2ErrorCodes.ACCESS_DENIED -> new SsoRefusal(SsoError.ACCESS_DENIED);
            case "authorization_request_not_found" -> new SsoRefusal(SsoError.SIGN_IN_EXPIRED);
            // The provider, or anyone who links to the callback, chooses the text of other codes.
            default ->
                    new SsoRefusal(
                            SsoError.SIGN_IN_FAILED,
                            null,
                            Map.of("error", PLAIN_CODE.matcher(code).matches() ? code : "other"));
        };
    }

    private String providerIn(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return providers
                .find(uri.substring(uri.lastIndexOf('/') + 1))
                .map(SsoProvider::id)
                .orElse("sso");
    }
}
