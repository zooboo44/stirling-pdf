package stirling.software.accounts.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.AccountAuthentication;
import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.ConditionalOnLogin;

import tools.jackson.databind.ObjectMapper;

/** Answers refusals made by the security chain with the same JSON as the endpoints. */
@Component
@ConditionalOnLogin
@RequiredArgsConstructor
class ProblemResponses implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException exception)
            throws IOException {
        write(
                response,
                new AccountProblem(HttpStatus.UNAUTHORIZED, "sign_in_required", "Sign in first."));
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException exception)
            throws IOException {
        write(response, problemFor(exception));
    }

    private static AccountProblem problemFor(AccessDeniedException exception) {
        if (exception instanceof CsrfException) {
            return new AccountProblem(
                    HttpStatus.FORBIDDEN,
                    "csrf_token_invalid",
                    "The X-XSRF-TOKEN header is missing or does not match the XSRF-TOKEN cookie.");
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof AccountAuthentication account
                && account.getPrincipal().mustChangePassword()) {
            return new AccountProblem(
                    HttpStatus.FORBIDDEN,
                    "password_change_required",
                    "Choose a new password first.");
        }
        return new AccountProblem(
                HttpStatus.FORBIDDEN, "forbidden", "Your account does not have access to this.");
    }

    private void write(HttpServletResponse response, AccountProblem problem) throws IOException {
        response.setStatus(problem.getStatus().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(objectMapper.writeValueAsString(problem.body()));
    }
}
