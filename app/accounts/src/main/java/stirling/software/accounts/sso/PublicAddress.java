package stirling.software.accounts.sso;

import java.net.URI;
import java.net.URISyntaxException;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.extern.slf4j.Slf4j;

import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.common.model.ApplicationProperties;

/**
 * Where browsers reach the application: {@code security.oauth2.redirectBaseUrl}, or whatever the
 * request says when that is blank.
 */
@Slf4j
@Component
@ConditionalOnLogin
class PublicAddress {

    private static final String CALLBACK = "/login/oauth2/code/{registrationId}";

    /** Without a trailing slash, or null. */
    private final String baseUrl;

    PublicAddress(ApplicationProperties properties) {
        String configured = properties.getSecurity().getOauth2().getRedirectBaseUrl();
        String stripped = configured == null ? "" : configured.strip().replaceAll("/+$", "");
        if (!stripped.isEmpty() && !isWebAddress(stripped)) {
            log.warn("Ignoring security.oauth2.redirectBaseUrl: it is not an http(s) address");
            stripped = "";
        }
        this.baseUrl = stripped.isEmpty() ? null : stripped;
    }

    static boolean isWebAddress(String text) {
        try {
            URI uri = new URI(text);
            return ("https".equalsIgnoreCase(uri.getScheme())
                            || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null
                    && uri.getRawUserInfo() == null
                    && uri.getRawQuery() == null
                    && uri.getRawFragment() == null;
        } catch (URISyntaxException e) {
            return false;
        }
    }

    /** In the template form that Spring Security expands for each request. */
    String callbackTemplate() {
        return (baseUrl == null ? "{baseUrl}" : baseUrl) + CALLBACK;
    }

    void redirectToApp(HttpServletRequest request, HttpServletResponse response) {
        redirect(response, root(request));
    }

    void redirectToSignIn(
            HttpServletRequest request, HttpServletResponse response, SsoError error) {
        redirect(response, root(request) + "login?error=" + error.code());
    }

    // The path a proxy publishes can differ from the context path it forwards to.
    private String root(HttpServletRequest request) {
        String path = baseUrl == null ? request.getContextPath() : URI.create(baseUrl).getRawPath();
        return "/" + path.replaceAll("^/+", "") + (path.isEmpty() ? "" : "/");
    }

    // Not sendRedirect, which may add the scheme and host this server sees, and behind a proxy
    // those can be the wrong ones. A bare path always stays on the browser's own origin.
    private static void redirect(HttpServletResponse response, String path) {
        response.setStatus(HttpStatus.FOUND.value());
        response.setHeader(HttpHeaders.LOCATION, path);
    }
}
