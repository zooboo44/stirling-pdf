package stirling.software.accounts.audit;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.server.PathContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.util.pattern.PathPattern;

import jakarta.servlet.http.HttpServletRequest;

import stirling.software.accounts.core.ConditionalOnLogin;

/**
 * Knows which requests ask for a document to be processed. Names them by the route declared in the
 * controller rather than by the path sent, which may hold ids or anything else a caller types.
 */
@Component
@ConditionalOnLogin
class ToolRoutes {

    private static final Set<String> CHANGING_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

    // Listed rather than excluded, so a new area is left out until someone checks that its routes
    // process documents.
    private static final List<String> AREAS =
            List.of(
                    "/api/v1/ai/tools/",
                    "/api/v1/analysis/",
                    "/api/v1/convert/",
                    "/api/v1/docparse/",
                    "/api/v1/filter/",
                    "/api/v1/form/",
                    "/api/v1/general/",
                    "/api/v1/integration/",
                    "/api/v1/misc/",
                    "/api/v1/pipeline/",
                    "/api/v1/security/");

    // Cancelling and cleaning up background jobs.
    private static final List<String> JOBS =
            List.of("/api/v1/general/job/", "/api/v1/general/jobs/");

    private final ObjectProvider<RequestMappingHandlerMapping> mappings;
    private volatile List<Route> routes;

    // The security filter chain is built before the controllers are mapped, so this must be lazy.
    ToolRoutes(
            @Qualifier("requestMappingHandlerMapping")
                    ObjectProvider<RequestMappingHandlerMapping> mappings) {
        this.mappings = mappings;
    }

    /** Empty for a request that is not for a tool, including one no controller would answer. */
    Optional<String> find(HttpServletRequest request) {
        if (!CHANGING_METHODS.contains(request.getMethod())) {
            return Optional.empty();
        }
        RequestMethod method = RequestMethod.valueOf(request.getMethod());
        PathContainer path = ServletRequestPathUtils.parse(request).pathWithinApplication();
        if (!isTool(path.value())) {
            return Optional.empty();
        }
        return routes().stream()
                .filter(route -> route.matches(method, path))
                .map(route -> route.pattern().getPatternString())
                .findFirst();
    }

    private static boolean isTool(String path) {
        return AREAS.stream().anyMatch(path::startsWith)
                && JOBS.stream().noneMatch(path::startsWith);
    }

    private List<Route> routes() {
        List<Route> known = routes;
        if (known == null) {
            known =
                    mappings.getObject().getHandlerMethods().keySet().stream()
                            .flatMap(mapping -> Route.of(mapping).stream())
                            .toList();
            routes = known;
        }
        return known;
    }

    private record Route(Set<RequestMethod> methods, PathPattern pattern) {

        static List<Route> of(RequestMappingInfo mapping) {
            if (mapping.getPathPatternsCondition() == null) {
                return List.of();
            }
            Set<RequestMethod> methods = mapping.getMethodsCondition().getMethods();
            return mapping.getPathPatternsCondition().getPatterns().stream()
                    .filter(pattern -> isTool(pattern.getPatternString()))
                    .map(pattern -> new Route(methods, pattern))
                    .toList();
        }

        boolean matches(RequestMethod method, PathContainer path) {
            return (methods.isEmpty() || methods.contains(method)) && pattern.matches(path);
        }
    }
}
