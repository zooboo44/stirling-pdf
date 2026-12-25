package stirling.software.SPDF.config;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import stirling.software.common.util.RequestUriUtils;

/**
 * Refuses multipart bodies where no endpoint takes one. The server stores such a body on disk, up
 * to the general upload limit, as soon as anything asks for a parameter, whatever the method. Pages
 * and single sign-on addresses need no sign-in, so without this a stranger could fill the disk.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class MultipartUploadFilter extends OncePerRequestFilter {

    private static final Set<String> UPLOAD_METHODS = Set.of("POST", "PUT", "PATCH");

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (isMultipart(request) && !mayUpload(request)) {
            response.setStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"error\":\"This address takes no uploads\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private static boolean isMultipart(HttpServletRequest request) {
        String type = request.getContentType();
        return type != null && type.strip().toLowerCase(Locale.ROOT).startsWith("multipart/");
    }

    private static boolean mayUpload(HttpServletRequest request) {
        try {
            return UPLOAD_METHODS.contains(request.getMethod())
                    && RequestUriUtils.normalizeUri(
                                    request.getContextPath(), request.getRequestURI())
                            .startsWith("/api/");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
