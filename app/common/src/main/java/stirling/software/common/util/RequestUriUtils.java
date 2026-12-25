package stirling.software.common.util;

import java.nio.charset.StandardCharsets;

import org.springframework.web.util.UriUtils;

public class RequestUriUtils {

    public static boolean isStaticResource(String requestURI) {
        return isStaticResource("", requestURI);
    }

    public static boolean isStaticResource(String contextPath, String requestURI) {
        String normalizedUri = normalizeUriOrNull(contextPath, requestURI);
        if (normalizedUri == null) {
            return false;
        }

        // API routes are never static except for the public status endpoint
        if (normalizedUri.startsWith("/api/")) {
            return normalizedUri.startsWith("/api/v1/info/status");
        }

        // Well-known static asset directories (backend + React build artifacts)
        if (normalizedUri.startsWith("/css/")
                || normalizedUri.startsWith("/fonts/")
                || normalizedUri.startsWith("/js/")
                || normalizedUri.startsWith("/images/")
                || normalizedUri.startsWith("/public/")
                || normalizedUri.startsWith("/pdfjs/")
                || normalizedUri.startsWith("/pdfium/")
                || normalizedUri.startsWith("/assets/")
                || normalizedUri.startsWith("/locales/")
                || normalizedUri.startsWith("/Login/")
                || normalizedUri.startsWith("/samples/")
                || normalizedUri.startsWith("/modern-logo/")
                || normalizedUri.startsWith("/og_images/")) {
            return true;
        }

        // Specific static files bundled with the frontend
        if ("/robots.txt".equals(normalizedUri)
                || "/favicon.ico".equals(normalizedUri)
                || "/manifest.json".equals(normalizedUri)
                || "/site.webmanifest".equals(normalizedUri)
                || "/index.html".equals(normalizedUri)) {
            return true;
        }

        // Login/error pages remain public
        if (normalizedUri.startsWith("/login") || normalizedUri.startsWith("/error")) {
            return true;
        }

        // Mobile pages reached by scanning a QR code (peer-to-peer, no backend auth
        // needed): /mobile-scanner uploads photos, /mobile-sign draws a signature.
        if (normalizedUri.startsWith("/mobile-scanner")
                || normalizedUri.startsWith("/mobile-sign")) {
            return true;
        }

        // Treat common static file extensions as static resources
        return normalizedUri.endsWith(".svg")
                || normalizedUri.endsWith(".png")
                || normalizedUri.endsWith(".ico")
                || normalizedUri.endsWith(".txt")
                || normalizedUri.endsWith(".webmanifest")
                || normalizedUri.endsWith(".js")
                || normalizedUri.endsWith(".css")
                || normalizedUri.endsWith(".mjs")
                || normalizedUri.endsWith(".html")
                || normalizedUri.endsWith(".toml")
                || normalizedUri.endsWith(".wasm");
    }

    public static boolean isFrontendRoute(String contextPath, String requestURI) {
        String normalizedUri = normalizeUriOrNull(contextPath, requestURI);
        if (normalizedUri == null) {
            return false;
        }

        // APIs are never treated as frontend routes
        if (normalizedUri.startsWith("/api/")) {
            return false;
        }

        // Blocklist of backend/non-frontend paths that should still go through filters.
        //
        // `/files` was historically a backend route; it is now a frontend route
        // owned by HomePage / FileManagerView. Direct-nav or refresh on /files
        // (or /files/<folder-uuid>) was returning the Spring auth filter's 401
        // JSON instead of serving index.html, so the SPA never got a chance to
        // mount and the user saw a raw error response. There are no `/files`
        // backend mappings at the servlet root - the real storage endpoints
        // live under `/api/v1/storage/files`, which is filtered out a few lines
        // up by the `startsWith("/api/")` guard.
        String[] backendOnlyPrefixes = {
            "/register",
            "/pipeline",
            "/pdfjs",
            "/fonts",
            "/images",
            "/css",
            "/js",
            "/swagger",
            "/v1/api-docs",
            "/actuator"
        };

        for (String prefix : backendOnlyPrefixes) {
            if (normalizedUri.equals(prefix) || normalizedUri.startsWith(prefix + "/")) {
                return false;
            }
        }

        if (normalizedUri.isBlank()) {
            return false;
        }

        // Allow root and any extensionless path (React Router will handle these)
        return !normalizedUri.contains(".");
    }

    public static boolean isTrackableResource(String requestURI) {
        return isTrackableResource("", requestURI);
    }

    public static boolean isTrackableResource(String contextPath, String requestURI) {
        return !(requestURI.startsWith("/js")
                || requestURI.startsWith("/v1/api-docs")
                || requestURI.endsWith("robots.txt")
                || requestURI.startsWith("/images")
                || requestURI.endsWith(".png")
                || requestURI.endsWith(".ico")
                || requestURI.endsWith(".css")
                || requestURI.endsWith(".txt")
                || requestURI.endsWith(".map")
                || requestURI.endsWith(".svg")
                || requestURI.endsWith(".js")
                || requestURI.endsWith(".toml")
                || requestURI.endsWith(".wasm")
                || requestURI.contains("swagger")
                || requestURI.startsWith("/api/v1/info")
                || requestURI.startsWith("/site.webmanifest")
                || requestURI.startsWith("/fonts")
                || requestURI.startsWith("/pdfjs")
                || requestURI.startsWith("/pdfium"));
    }

    public static String normalizeUri(String contextPath, String requestURI) {
        String decodedUri = UriUtils.decode(requestURI, StandardCharsets.UTF_8);
        if (contextPath != null && !contextPath.isBlank()) {
            String decodedContextPath = UriUtils.decode(contextPath, StandardCharsets.UTF_8);
            if (decodedUri.startsWith(decodedContextPath)) {
                return decodedUri.substring(decodedContextPath.length());
            }
        }
        return decodedUri;
    }

    public static boolean isApiRequest(String contextPath, String requestURI) {
        String normalizedUri = normalizeUriOrNull(contextPath, requestURI);
        return normalizedUri == null || normalizedUri.startsWith("/api/");
    }

    private static String normalizeUriOrNull(String contextPath, String requestURI) {
        if (requestURI == null) {
            return null;
        }
        try {
            return normalizeUri(contextPath, requestURI);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
