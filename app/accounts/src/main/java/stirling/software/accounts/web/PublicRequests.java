package stirling.software.accounts.web;

import java.util.Set;

import org.springframework.http.HttpMethod;
import org.springframework.security.web.util.matcher.RequestMatcher;

import jakarta.servlet.http.HttpServletRequest;

import stirling.software.common.util.RequestUriUtils;

/**
 * The requests that need no sign-in. API paths are listed one by one; outside {@code /api} the web
 * app's files and pages are public, since the sign-in screen is one of them.
 */
final class PublicRequests implements RequestMatcher {

    private static final Set<String> READABLE =
            Set.of(
                    "/api/v1/accounts/status",
                    "/api/v1/config/app-config",
                    "/api/v1/info/status",
                    "/api/v1/info/health",
                    "/actuator/health",
                    "/actuator/health/liveness",
                    "/actuator/health/readiness");

    // The phone that scanned a QR code has no session. The random id in the path stands in for one.
    static final String PHONE_UPLOAD = "/api/v1/mobile-scanner/upload/";
    private static final String PHONE_CHECK = "/api/v1/mobile-scanner/validate-session/";

    private static final Set<String> POSTABLE =
            Set.of("/api/v1/accounts/setup", "/api/v1/accounts/session");

    @Override
    public boolean matches(HttpServletRequest request) {
        String contextPath = request.getContextPath();
        String uri = request.getRequestURI();
        String path;
        try {
            path = RequestUriUtils.normalizeUri(contextPath, uri);
        } catch (IllegalArgumentException e) {
            return false;
        }
        String method = request.getMethod();
        if (HttpMethod.POST.matches(method)) {
            return POSTABLE.contains(path) || path.startsWith(PHONE_UPLOAD);
        }
        if (!HttpMethod.GET.matches(method) && !HttpMethod.HEAD.matches(method)) {
            return false;
        }
        if (READABLE.contains(path) || path.startsWith(PHONE_CHECK)) {
            return true;
        }
        return !isServerPath(path)
                && (RequestUriUtils.isStaticResource(contextPath, uri)
                        || RequestUriUtils.isFrontendRoute(contextPath, uri));
    }

    // Static files are recognised by extension, which must not open "/actuator/loggers/a.js".
    private static boolean isServerPath(String path) {
        return path.startsWith("/api/")
                || path.startsWith("/actuator")
                || path.startsWith("/v1/api-docs");
    }
}
