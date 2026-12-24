package stirling.software.accounts.core;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;

import lombok.Getter;

/**
 * A request this module refuses. Endpoints answer with {@link #body()}; the code is stable for
 * clients to branch on, and the message is shown to users, so it must not carry secrets.
 */
@Getter
public class AccountProblem extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final HttpStatus status;
    private final String code;

    public AccountProblem(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static AccountProblem notFound() {
        return new AccountProblem(HttpStatus.NOT_FOUND, "not_found", "Not found.");
    }

    /** RFC 9457 problem details, with the code as an extension member. */
    public Map<String, Object> body() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "about:blank");
        body.put("title", status.getReasonPhrase());
        body.put("status", status.value());
        body.put("detail", getMessage());
        body.put("code", code);
        return body;
    }
}
