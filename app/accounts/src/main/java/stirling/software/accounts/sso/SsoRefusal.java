package stirling.software.accounts.sso;

import java.util.Map;

import org.springframework.security.core.AuthenticationException;

import lombok.Getter;

/** Ends a sign-in with a reason of ours rather than one of Spring Security's. */
@Getter
class SsoRefusal extends AuthenticationException {

    private static final long serialVersionUID = 1L;

    private final SsoError error;

    /** Username of the account the identity belongs to, or null if it belongs to none. */
    private final String account;

    /** Added to the published event, so an administrator can tell who was refused. */
    private final transient Map<String, Object> details;

    SsoRefusal(SsoError error) {
        this(error, null, Map.of());
    }

    SsoRefusal(SsoError error, String account, Map<String, Object> details) {
        super(error.code());
        this.error = error;
        this.account = account;
        this.details = details;
    }
}
