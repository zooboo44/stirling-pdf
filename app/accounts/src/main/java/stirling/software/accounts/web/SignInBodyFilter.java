package stirling.software.accounts.web;

import java.io.IOException;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.common.util.RequestUriUtils;

/**
 * Lets only a short JSON body reach the two endpoints that anyone may post to. The server would
 * otherwise accept up to the general upload limit there, and store a multipart body on disk.
 */
@Component
@ConditionalOnLogin
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
class SignInBodyFilter extends OncePerRequestFilter {

    static final int MAX_BYTES = 16 * 1024;

    private final ProblemResponses problems;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!"POST".equals(request.getMethod())) {
            return true;
        }
        try {
            return !PublicRequests.SIGN_IN.contains(
                    RequestUriUtils.normalizeUri(
                            request.getContextPath(), request.getRequestURI()));
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long length = request.getContentLengthLong();
        if (!isJson(request.getContentType())) {
            refuse(response, HttpStatus.UNSUPPORTED_MEDIA_TYPE, "json_required", "Send JSON.");
        } else if (length < 0) {
            refuse(
                    response,
                    HttpStatus.LENGTH_REQUIRED,
                    "length_required",
                    "The Content-Length header is missing.");
        } else if (length > MAX_BYTES) {
            refuse(
                    response,
                    HttpStatus.CONTENT_TOO_LARGE,
                    "body_too_large",
                    "The request is too large.");
        } else {
            chain.doFilter(request, response);
        }
    }

    private void refuse(
            HttpServletResponse response, HttpStatus status, String code, String message)
            throws IOException {
        problems.write(response, new AccountProblem(status, code, message));
    }

    private static boolean isJson(String contentType) {
        try {
            return contentType != null
                    && MediaType.APPLICATION_JSON.isCompatibleWith(
                            MediaType.parseMediaType(contentType));
        } catch (InvalidMediaTypeException e) {
            return false;
        }
    }
}
