package stirling.software.SPDF.controller.web;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;
import org.springframework.web.servlet.function.support.RouterFunctionMapping;
import org.springframework.web.util.HtmlUtils;

import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;

import stirling.software.common.configuration.InstallationPathConfig;

@Controller
public class ReactRoutingController {

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(ReactRoutingController.class);
    private static final Pattern BASE_HREF_PATTERN =
            Pattern.compile("<base href=\\\"[^\\\"]*\\\"\\s*/?>");
    // Clean URL segment: no dots, slashes or traversal - matches the prerendered
    // file naming (e.g. compress -> compress.html, settings/people).
    private static final Pattern SAFE_SEGMENT = Pattern.compile("[A-Za-z0-9_-]+");
    // Static HTML that is not a prerendered SPA route.
    private static final Set<String> NON_ROUTE_HTML =
            Set.of("index", "api-landing", "mobile-upload", "mobile-sign");
    // Route keys that have a prerendered file, discovered once at startup. Requests
    // outside it never reach disk or the cache, so it cannot be grown by a caller.
    private volatile Set<String> prerenderedRoutes = Set.of();
    // Route key -> processed prerendered HTML; bounded by prerenderedRoutes.
    private final Map<String, String> prerenderedCache = new ConcurrentHashMap<>();

    // First path segments owned by the backend or static assets, never SPA routes.
    // Mirrors the exclusion regexes on forwardRootPaths/forwardNestedPaths below.
    private static final Set<String> NON_SPA_FIRST_SEGMENTS =
            Set.of(
                    "api",
                    "static",
                    "pipeline",
                    "pdfjs",
                    "pdfium",
                    "vendor",
                    "fonts",
                    "images",
                    "css",
                    "js",
                    "assets",
                    "locales",
                    "modern-logo",
                    "Login",
                    "og_images",
                    "samples");

    // After the annotated controllers (order 0), before the resource chain
    // (LOWEST_PRECEDENCE - 1).
    private static final int SPA_FALLBACK_ORDER = Ordered.LOWEST_PRECEDENCE - 2;

    @Value("${server.servlet.context-path:/}")
    private String contextPath;

    private String cachedIndexHtml;
    private boolean indexHtmlExists = false;
    private boolean useExternalIndexHtml = false;
    private boolean loggedMissingIndex = false;
    private String cachedMobileUploadHtml;
    private boolean mobileUploadHtmlExists = false;
    private String cachedMobileSignHtml;
    private boolean mobileSignHtmlExists = false;

    @PostConstruct
    public void init() {
        log.debug("Static files custom path: {}", InstallationPathConfig.getStaticPath());

        // Desktop (Tauri) serves the SPA from its bundled webview, so a phone scanning the QR can't
        // load the React /mobile-scanner or /mobile-sign routes from the local backend. Cache the
        // self-contained static pages to serve at those routes in desktop mode instead.
        this.cachedMobileUploadHtml = readStaticHtml("mobile-upload.html");
        this.mobileUploadHtmlExists = this.cachedMobileUploadHtml != null;
        this.cachedMobileSignHtml = readStaticHtml("mobile-sign.html");
        this.mobileSignHtmlExists = this.cachedMobileSignHtml != null;

        this.prerenderedCache.clear();
        this.prerenderedRoutes = discoverPrerenderedRoutes();
        log.debug("Prerendered SPA route pages found: {}", prerenderedRoutes.size());

        // Check for external index.html first (customFiles/static/)
        Path externalIndexPath = Path.of(InstallationPathConfig.getStaticPath(), "index.html");
        log.debug("Checking for custom index.html at: {}", externalIndexPath);
        if (Files.exists(externalIndexPath) && Files.isReadable(externalIndexPath)) {
            log.info("Using custom index.html from: {}", externalIndexPath);
            this.cachedIndexHtml = processIndexHtml();
            this.indexHtmlExists = true;
            this.useExternalIndexHtml = true;
            return;
        }

        // Fall back to classpath index.html
        ClassPathResource resource = new ClassPathResource("static/index.html");
        if (resource.exists()) {
            this.cachedIndexHtml = processIndexHtml();
            this.indexHtmlExists = true;
            this.useExternalIndexHtml = false;
            return;
        }

        // Neither external nor classpath index.html exists - cache fallback once
        this.cachedIndexHtml = buildFallbackHtml();
        this.indexHtmlExists = true;
        this.useExternalIndexHtml = false;
        this.loggedMissingIndex = true;
        log.warn(
                "index.html not found in classpath or custom path; using lightweight fallback page");
    }

    private String processIndexHtml() {
        try {
            Resource resource = getIndexHtmlResource();

            if (!resource.exists()) {
                if (!loggedMissingIndex) {
                    log.warn("index.html not found, using lightweight fallback page");
                    loggedMissingIndex = true;
                }
                return buildFallbackHtml();
            }

            try (InputStream inputStream = resource.getInputStream()) {
                String html = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
                return applyContextPath(html);
            }
        } catch (Exception ex) {
            if (!loggedMissingIndex) {
                log.warn("index.html not found, using lightweight fallback page", ex);
                loggedMissingIndex = true;
            }
            return buildFallbackHtml();
        }
    }

    // Apply the deploy's context path to a built HTML shell: fill %BASE_URL%,
    // rewrite the baked <base href>, and expose the API base to the SPA.
    private String applyContextPath(String html) {
        String baseUrl = contextPath.endsWith("/") ? contextPath : contextPath + "/";
        html = html.replace("%BASE_URL%", baseUrl);
        html =
                BASE_HREF_PATTERN
                        .matcher(html)
                        .replaceFirst("<base href=\\\"" + baseUrl + "\\\" />");
        String contextPathScript =
                "<script>window.STIRLING_PDF_API_BASE_URL = '" + baseUrl + "';</script>";
        return html.replace("</head>", contextPathScript + "</head>");
    }

    // Serve the prerendered per-route HTML (e.g. compress.html) for a clean URL so
    // crawlers and link unfurlers get the route's title/OG/canonical/JSON-LD. Falls
    // back to the generic index.html shell when no prerendered page exists.
    private ResponseEntity<String> servePrerenderedOrIndex(
            HttpServletRequest request, String... segments) {
        String html = lookupPrerendered(segments);
        if (html != null) {
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noCache().mustRevalidate())
                    .contentType(MediaType.TEXT_HTML)
                    .body(html);
        }
        return serveIndexHtml(request);
    }

    private String lookupPrerendered(String... segments) {
        if (segments == null || segments.length == 0) {
            return null;
        }
        for (String segment : segments) {
            if (segment == null || !SAFE_SEGMENT.matcher(segment).matches()) {
                return null;
            }
        }
        String key = String.join("/", segments);
        if (!prerenderedRoutes.contains(key)) {
            return null;
        }
        String cached = prerenderedCache.get(key);
        if (cached != null) {
            return cached;
        }
        String html = readStaticHtml(key + ".html");
        if (html == null) {
            return null;
        }
        String processed = applyContextPath(html);
        prerenderedCache.put(key, processed);
        return processed;
    }

    // Index the prerendered route pages that actually exist so serving them never
    // needs a lookup keyed on an arbitrary request path.
    private Set<String> discoverPrerenderedRoutes() {
        Set<String> routes = new HashSet<>();
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        // One and two segments - the depths forwardRootPaths/forwardNestedPaths serve.
        for (String pattern : List.of("classpath:/static/*.html", "classpath:/static/*/*.html")) {
            try {
                for (Resource resource : resolver.getResources(pattern)) {
                    addPrerenderedRoute(routes, resource.getURL().getPath());
                }
            } catch (Exception ex) {
                log.debug("Could not scan {} for prerendered pages", pattern, ex);
            }
        }
        // The custom static dir wins in readStaticHtml, so it must be indexed too.
        Path externalRoot = Path.of(InstallationPathConfig.getStaticPath());
        if (Files.isDirectory(externalRoot)) {
            try (Stream<Path> paths = Files.walk(externalRoot, 2)) {
                paths.filter(p -> p.toString().endsWith(".html"))
                        .forEach(p -> addPrerenderedRoute(routes, externalRoot.relativize(p)));
            } catch (Exception ex) {
                log.debug("Could not scan {} for prerendered pages", externalRoot, ex);
            }
        }
        return Set.copyOf(routes);
    }

    private static void addPrerenderedRoute(Set<String> routes, Path relative) {
        addPrerenderedRoute(routes, relative.toString().replace('\\', '/'));
    }

    // `location` is a resource path/URL; only the part after the static root and
    // before ".html" is the route key (e.g. .../static/settings/people.html).
    private static void addPrerenderedRoute(Set<String> routes, String location) {
        if (!location.endsWith(".html")) {
            return;
        }
        int staticIndex = location.lastIndexOf("static/");
        String key =
                staticIndex < 0 ? location : location.substring(staticIndex + "static/".length());
        key = key.substring(0, key.length() - ".html".length());
        String[] segments = key.split("/");
        if (segments.length == 0 || segments.length > 2 || NON_ROUTE_HTML.contains(key)) {
            return;
        }
        for (String segment : segments) {
            if (!SAFE_SEGMENT.matcher(segment).matches()) {
                return;
            }
        }
        routes.add(key);
    }

    private Resource getIndexHtmlResource() {
        // Check external location first
        Path externalIndexPath = Path.of(InstallationPathConfig.getStaticPath(), "index.html");
        if (Files.exists(externalIndexPath) && Files.isReadable(externalIndexPath)) {
            return new FileSystemResource(externalIndexPath.toFile());
        }

        // Fall back to classpath
        return new ClassPathResource("static/index.html");
    }

    private String readStaticHtml(String filename) {
        try {
            Path external = Path.of(InstallationPathConfig.getStaticPath(), filename);
            if (Files.exists(external) && Files.isReadable(external)) {
                return Files.readString(external, StandardCharsets.UTF_8);
            }
            ClassPathResource resource = new ClassPathResource("static/" + filename);
            if (resource.exists()) {
                try (InputStream in = resource.getInputStream()) {
                    return new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        } catch (Exception ex) {
            log.warn("Failed to read static HTML {}", filename, ex);
        }
        return null;
    }

    private static boolean isDesktopMode() {
        return Boolean.parseBoolean(System.getProperty("STIRLING_PDF_TAURI_MODE", "false"));
    }

    @GetMapping(
            value = {"/", "/index.html"},
            produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> serveRootPage(HttpServletRequest request) {
        return serveIndexHtml(request);
    }

    public ResponseEntity<String> serveIndexHtml(HttpServletRequest request) {
        try {
            if (indexHtmlExists && cachedIndexHtml != null) {
                return ResponseEntity.ok()
                        .cacheControl(CacheControl.noCache().mustRevalidate())
                        .contentType(MediaType.TEXT_HTML)
                        .body(cachedIndexHtml);
            }
            // Fallback: process on each request (dev mode or cache failed)
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noCache().mustRevalidate())
                    .contentType(MediaType.TEXT_HTML)
                    .body(processIndexHtml());
        } catch (Exception ex) {
            log.error("Failed to serve index.html, returning fallback", ex);
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noCache().mustRevalidate())
                    .contentType(MediaType.TEXT_HTML)
                    .body(buildFallbackHtml());
        }
    }

    @GetMapping(value = "/auth/callback", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> serveAuthCallback(HttpServletRequest request) {
        return serveIndexHtml(request);
    }

    @GetMapping(value = "/mobile-scanner", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> serveMobileScanner(HttpServletRequest request) {
        if (isDesktopMode() && mobileUploadHtmlExists) {
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noCache().mustRevalidate())
                    .contentType(MediaType.TEXT_HTML)
                    .body(cachedMobileUploadHtml);
        }
        return serveIndexHtml(request);
    }

    @GetMapping(value = "/mobile-sign", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> serveMobileSign(HttpServletRequest request) {
        if (isDesktopMode() && mobileSignHtmlExists) {
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noCache().mustRevalidate())
                    .contentType(MediaType.TEXT_HTML)
                    .body(cachedMobileSignHtml);
        }
        return serveIndexHtml(request);
    }

    // `files` was historically a backend static-asset directory and was therefore
    // in the exclusion list - removing it lets /files and /files/<folder-uuid>
    // forward to the SPA index.html, which is what FileManagerView expects.
    // (Real storage endpoints live under /api/v1/storage/files, already
    // excluded by the leading `api` token in the same regex.)
    @GetMapping(
            "/{path:^(?!api|static|robots\\.txt|favicon\\.ico|manifest.*\\.json|pipeline|pdfjs|pdfium|vendor|fonts|images|css|js|assets|locales|modern-logo|Login|og_images|samples)[^\\.]*$}")
    public ResponseEntity<String> forwardRootPaths(
            HttpServletRequest request, @PathVariable("path") String path) throws IOException {
        return servePrerenderedOrIndex(request, path);
    }

    @GetMapping(
            "/{path:^(?!api|static|pipeline|pdfjs|pdfium|vendor|fonts|images|css|js|assets|locales|modern-logo|Login|og_images|samples)[^\\.]*}/{subpath:^(?!.*\\.).*$}")
    public ResponseEntity<String> forwardNestedPaths(
            HttpServletRequest request,
            @PathVariable("path") String path,
            @PathVariable("subpath") String subpath)
            throws IOException {
        return servePrerenderedOrIndex(request, path, subpath);
    }

    // The regex mappings above only cover 1- and 2-segment paths (Spring path variables cannot
    // span '/'), so deep SPA links like /processor/pipelines/new 404d on direct navigation.
    //
    // Registered as its own mapping rather than exposed as a bare RouterFunction @Bean:
    // Spring's own RouterFunctionMapping is ordered -1, ahead of the annotated controllers at
    // order 0, so a plain bean would shadow every dot-free backend route the denylist below
    // does not name (/v1/api-docs, /error, /actuator, ...). LOWEST_PRECEDENCE - 2 puts it after
    // the controllers and before the resource chain (LOWEST_PRECEDENCE - 1), which is the only
    // position where a catch-all fallback is safe.
    @Bean
    public RouterFunctionMapping spaDeepLinkFallbackMapping() {
        RouterFunction<ServerResponse> fallback =
                RouterFunctions.route(
                        request -> {
                            HttpServletRequest servletRequest = request.servletRequest();
                            return "GET".equals(servletRequest.getMethod())
                                    && isSpaFallbackRoute(
                                            stripContextPath(
                                                    servletRequest.getContextPath(),
                                                    servletRequest.getRequestURI()));
                        },
                        request ->
                                ServerResponse.ok()
                                        .cacheControl(CacheControl.noCache().mustRevalidate())
                                        .contentType(MediaType.TEXT_HTML)
                                        .body(serveIndexHtml(request.servletRequest()).getBody()));
        RouterFunctionMapping mapping = new RouterFunctionMapping(fallback);
        mapping.setOrder(SPA_FALLBACK_ORDER);
        mapping.setMessageConverters(
                List.of(new StringHttpMessageConverter(StandardCharsets.UTF_8)));
        return mapping;
    }

    // Dot-free paths only, so requests for real files still fall through to the resource
    // handlers. This is a denylist, so it is only safe because the mapping above runs after
    // the annotated controllers - see spaDeepLinkFallbackMapping.
    static boolean isSpaFallbackRoute(String path) {
        if (path == null || path.isEmpty() || "/".equals(path) || path.indexOf('.') >= 0) {
            return false;
        }
        String[] segments = (path.startsWith("/") ? path.substring(1) : path).split("/");
        return segments.length > 0
                && !segments[0].isEmpty()
                && !NON_SPA_FIRST_SEGMENTS.contains(segments[0]);
    }

    private static String stripContextPath(String contextPath, String uri) {
        if (contextPath != null && !contextPath.isBlank() && uri.startsWith(contextPath)) {
            return uri.substring(contextPath.length());
        }
        return uri;
    }

    private String buildFallbackHtml() {
        String baseUrl = contextPath.endsWith("/") ? contextPath : contextPath + "/";
        return """
                <!doctype html>
                <html>
                  <head>
                    <meta charset="utf-8" />
                    <base href="%s" />
                    <title>Stirling PDF</title>
                  </head>
                  <body>
                    <p>Stirling PDF is running, but its web app was not included in this build.</p>
                  </body>
                </html>
                """
                .formatted(HtmlUtils.htmlEscape(baseUrl));
    }
}
