package stirling.software.accounts.web;

import java.util.Map;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.ConditionalOnLogin;

/** Ordered first because the application's own handler takes every {@link RuntimeException}. */
@RestControllerAdvice("stirling.software.accounts")
@Order(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnLogin
class AccountProblemHandler {

    @ExceptionHandler
    ResponseEntity<Map<String, Object>> handle(AccountProblem problem) {
        return ResponseEntity.status(problem.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem.body());
    }
}
