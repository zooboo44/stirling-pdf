package stirling.software.common.util;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class RequestUriUtilsTest {

    // --- isStaticResource tests ---

    @Test
    void testIsStaticResource_nullUri() {
        assertFalse(RequestUriUtils.isStaticResource(null));
    }

    @Test
    void testIsStaticResource_cssDirectory() {
        assertTrue(RequestUriUtils.isStaticResource("/css/style.css"));
    }

    @Test
    void testIsStaticResource_jsDirectory() {
        assertTrue(RequestUriUtils.isStaticResource("/js/app.js"));
    }

    @Test
    void testIsStaticResource_imagesDirectory() {
        assertTrue(RequestUriUtils.isStaticResource("/images/logo.png"));
    }

    @Test
    void testIsStaticResource_robotsTxt() {
        assertTrue(RequestUriUtils.isStaticResource("/robots.txt"));
    }

    @Test
    void testIsStaticResource_faviconIco() {
        assertTrue(RequestUriUtils.isStaticResource("/favicon.ico"));
    }

    @Test
    void testIsStaticResource_loginPath() {
        assertTrue(RequestUriUtils.isStaticResource("/login"));
    }

    @Test
    void testIsStaticResource_errorPath() {
        assertTrue(RequestUriUtils.isStaticResource("/error"));
    }

    @Test
    void testIsStaticResource_svgExtension() {
        assertTrue(RequestUriUtils.isStaticResource("/some/path/icon.svg"));
    }

    @Test
    void testIsStaticResource_apiRoute_notStatic() {
        assertFalse(RequestUriUtils.isStaticResource("/api/v1/convert"));
    }

    @Test
    void testIsStaticResource_percentEncodedApiRoute_notStatic() {
        assertFalse(RequestUriUtils.isStaticResource("/%61pi/v1/general/files/report.png"));
        assertFalse(RequestUriUtils.isStaticResource("/app", "/%61pp/a%70i/v1/x.js"));
    }

    @Test
    void testIsStaticResource_apiStatusEndpoint() {
        assertTrue(RequestUriUtils.isStaticResource("/api/v1/info/status"));
    }

    @Test
    void testIsStaticResource_withContextPath() {
        assertTrue(RequestUriUtils.isStaticResource("/app", "/app/css/style.css"));
    }

    @Test
    void testIsStaticResource_mobileScannerPath() {
        assertTrue(RequestUriUtils.isStaticResource("/mobile-scanner"));
    }

    @Test
    void testIsStaticResource_mobileSignPath() {
        // The phone-side signature drawing page, reached from the Sign tool QR code.
        assertTrue(RequestUriUtils.isStaticResource("/mobile-sign"));
        assertTrue(RequestUriUtils.isStaticResource("/app", "/app/mobile-sign"));
    }

    // --- isFrontendRoute tests ---

    @Test
    void testIsFrontendRoute_nullUri() {
        assertFalse(RequestUriUtils.isFrontendRoute("", null));
    }

    @Test
    void testIsFrontendRoute_apiPath() {
        assertFalse(RequestUriUtils.isFrontendRoute("", "/api/v1/convert"));
    }

    @Test
    void testIsFrontendRoute_percentEncodedApiPath() {
        assertFalse(RequestUriUtils.isFrontendRoute("", "/%61pi/v1/info/load/all"));
        assertFalse(RequestUriUtils.isFrontendRoute("", "/a%70%69/v1/info/load/all"));
        assertFalse(RequestUriUtils.isFrontendRoute("/app", "/app/%61pi/v1/info/load/all"));
        assertFalse(RequestUriUtils.isFrontendRoute("/app", "/%61pp/api/v1/info/load/all"));
        assertFalse(RequestUriUtils.isFrontendRoute("", "/%61ctuator/prometheus"));
    }

    @Test
    void testIsFrontendRoute_backendOnlyPath() {
        assertFalse(RequestUriUtils.isFrontendRoute("", "/swagger"));
        assertFalse(RequestUriUtils.isFrontendRoute("", "/register"));
        assertFalse(RequestUriUtils.isFrontendRoute("", "/actuator"));
    }

    @Test
    void testIsFrontendRoute_extensionlessPath() {
        assertTrue(RequestUriUtils.isFrontendRoute("", "/merge"));
        assertTrue(RequestUriUtils.isFrontendRoute("", "/split-pdf"));
    }

    @Test
    void testIsFrontendRoute_editorRouteOwnedByFrontend() {
        // /editor (and its tool routes) is an SPA route: a direct-nav/refresh must
        // serve index.html, not the auth filter's 302-to-/login. Regression test for
        // the editor moving from / to /editor, whose refresh bounced processor users
        // to the processor because the redirect dropped the return path.
        assertTrue(RequestUriUtils.isFrontendRoute("", "/editor"));
        assertTrue(RequestUriUtils.isFrontendRoute("/app", "/app/editor"));
    }

    @Test
    void testIsFrontendRoute_filesRouteOwnedByFrontend() {
        // /files and /files/<folder-uuid> are FileManagerView routes - they
        // must fall through to the SPA index.html, not get blocked by the
        // backend auth filter. Regression test for direct-nav/refresh on
        // the file manager returning a 401 JSON.
        assertTrue(RequestUriUtils.isFrontendRoute("", "/files"));
        assertTrue(
                RequestUriUtils.isFrontendRoute("", "/files/3331910a-4155-4f71-8111-e38c896bc458"));
    }

    @Test
    void testIsFrontendRoute_pathWithExtension() {
        assertFalse(RequestUriUtils.isFrontendRoute("", "/some/file.pdf"));
    }

    @Test
    void testIsFrontendRoute_blankPath() {
        assertFalse(RequestUriUtils.isFrontendRoute("", ""));
    }

    // --- isTrackableResource tests ---

    @Test
    void testIsTrackableResource_jsPath() {
        assertFalse(RequestUriUtils.isTrackableResource("/js/app.js"));
    }

    @Test
    void testIsTrackableResource_cssFile() {
        assertFalse(RequestUriUtils.isTrackableResource("/some/file.css"));
    }

    @Test
    void testIsTrackableResource_apiPage() {
        assertTrue(RequestUriUtils.isTrackableResource("/api/v1/convert"));
    }

    @Test
    void testIsTrackableResource_swaggerPath() {
        assertFalse(RequestUriUtils.isTrackableResource("/swagger-ui/index.html"));
    }

    @Test
    void testIsTrackableResource_infoApi() {
        assertFalse(RequestUriUtils.isTrackableResource("/api/v1/info/status"));
    }

    // --- invite-accept SPA bootstrap ---

    @Test
    void testNormalizeUri_decodesAndStripsContextPath() {
        assertEquals(
                "/api/v1/info/load/all",
                RequestUriUtils.normalizeUri("", "/%61pi/v1/info/load/all"));
        assertEquals(
                "/api/v1/info/load/all",
                RequestUriUtils.normalizeUri(null, "/%61pi/v1/info/load/all"));
        assertEquals(
                "/actuator/prometheus", RequestUriUtils.normalizeUri("", "/%61ctuator/prometheus"));
        assertEquals("/api/x.png", RequestUriUtils.normalizeUri("", "/a%70i/x.png"));
        assertEquals("/api/v1/x", RequestUriUtils.normalizeUri("/app", "/app/%61pi/v1/x"));
        assertEquals("/api/v1/x", RequestUriUtils.normalizeUri("/app", "/%61pp/api/v1/x"));
        assertEquals("/files/abc", RequestUriUtils.normalizeUri("/app", "/app/files/abc"));
        assertEquals("/", RequestUriUtils.normalizeUri("", "/"));
    }

    @Test
    void testNormalizeUri_malformedEscapeThrows() {
        assertThrows(
                IllegalArgumentException.class, () -> RequestUriUtils.normalizeUri("", "/%zz"));
        assertThrows(
                IllegalArgumentException.class, () -> RequestUriUtils.normalizeUri("", "/api%"));
    }

    @Test
    void testEncodedApiPaths_areNeitherPublicNorFrontend() {
        for (String uri :
                new String[] {
                    "/%61pi/v1/info/load/all", "/%61ctuator/prometheus", "/a%70i/x.png"
                }) {
            assertFalse(RequestUriUtils.isFrontendRoute("", uri), uri);
            assertFalse(RequestUriUtils.isStaticResource("", uri), uri);
            assertFalse(RequestUriUtils.isFrontendRoute("/app", "/app" + uri), uri);
            assertFalse(RequestUriUtils.isStaticResource("/app", "/app" + uri), uri);
        }
    }

    @Test
    void testMalformedEscape_failsClosed() {
        assertFalse(RequestUriUtils.isFrontendRoute("", "/%zz"));
        assertFalse(RequestUriUtils.isStaticResource("", "/%zz.png"));
        assertTrue(RequestUriUtils.isApiRequest("", "/%zz"));
    }

    @Test
    void testIsApiRequest() {
        assertTrue(RequestUriUtils.isApiRequest("", "/api/v1/info/load/all"));
        assertTrue(RequestUriUtils.isApiRequest("", "/%61pi/v1/info/load/all"));
        assertTrue(RequestUriUtils.isApiRequest("/app", "/app/a%70i/v1/x"));
        assertFalse(RequestUriUtils.isApiRequest("", "/"));
        assertFalse(RequestUriUtils.isApiRequest("", "/login"));
        assertFalse(RequestUriUtils.isApiRequest("/app", "/app/files/abc"));
    }

    @Test
    void testLegitimateRoutes_classifyAsBefore() {
        for (String ctx : new String[] {"", "/app"}) {
            assertTrue(RequestUriUtils.isFrontendRoute(ctx, ctx + "/"), ctx);
            assertTrue(RequestUriUtils.isFrontendRoute(ctx, ctx + "/files/abc"), ctx);
            assertTrue(RequestUriUtils.isFrontendRoute(ctx, ctx + "/settings/people"), ctx);
            assertTrue(RequestUriUtils.isStaticResource(ctx, ctx + "/login"), ctx);
            assertTrue(RequestUriUtils.isStaticResource(ctx, ctx + "/api/v1/info/status"), ctx);
            assertFalse(RequestUriUtils.isFrontendRoute(ctx, ctx + "/api/v1/info/load/all"), ctx);
            assertFalse(RequestUriUtils.isFrontendRoute(ctx, ctx + "/actuator/prometheus"), ctx);
        }
    }
}
