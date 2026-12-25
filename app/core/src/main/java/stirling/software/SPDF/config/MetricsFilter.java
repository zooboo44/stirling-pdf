package stirling.software.SPDF.config;

import java.io.IOException;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import lombok.RequiredArgsConstructor;

import stirling.software.common.util.RequestUriUtils;

@Component
@RequiredArgsConstructor
public class MetricsFilter extends OncePerRequestFilter {

    // Outside /api any address answers with the web app, so the names are the caller's choice.
    private static final int MAX_PAGES = 200;

    private final MeterRegistry meterRegistry;
    private final Set<String> pages = ConcurrentHashMap.newKeySet();

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (!RequestUriUtils.isTrackableResource(
                request.getContextPath(), request.getRequestURI())) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            String uri = countedUri(request);

            if (uri != null) {
                // A stranger can have any number of sessions, by starting a single sign-on.
                HttpSession session =
                        request.getUserPrincipal() == null ? null : request.getSession(false);
                String sessionId = (session != null) ? session.getId() : "no-session";
                Counter counter =
                        Counter.builder("http.requests")
                                .tag("session", sessionId)
                                .tag("method", countedMethod(request.getMethod()))
                                .tag("uri", uri)
                                .register(meterRegistry);

                counter.increment();
            }
        }
    }

    private static String countedMethod(String method) {
        return Arrays.asList(HttpMethod.values()).contains(HttpMethod.valueOf(method))
                ? method
                : "OTHER";
    }

    private String countedUri(HttpServletRequest request) {
        String contextPath = request.getContextPath();
        String requestUri = request.getRequestURI();
        String path =
                requestUri.startsWith(contextPath)
                        ? requestUri.substring(contextPath.length())
                        : requestUri;

        if (path.startsWith("/api/")) {
            Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
            return pattern instanceof String s && s.startsWith("/api/") ? contextPath + s : null;
        }

        int secondSlash = path.indexOf('/', 1);
        String page = secondSlash < 0 ? path : path.substring(0, secondSlash);
        boolean counted = pages.contains(page) || (pages.size() < MAX_PAGES && pages.add(page));
        return contextPath + (counted ? page : "/other");
    }
}
