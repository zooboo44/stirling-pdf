package stirling.software.accounts.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Something worth auditing, published as a Spring application event on the thread that caused it.
 *
 * <p>A change is published inside the transaction that makes it, and a failed sign-in may be
 * published outside any transaction. A listener that must not record changes that roll back should
 * therefore be {@code @TransactionalEventListener(fallbackExecution = true)} and write in a
 * transaction of its own.
 *
 * @param actor username of whoever acted, or {@link #ANONYMOUS} or {@link #SYSTEM}. A failed
 *     sign-in that matches no account is anonymous: people type passwords into the wrong field.
 * @param action one of the constants here, or a name in the same {@code area.verb} form
 * @param target what was acted on, usually a username; may be null
 * @param clientIp null outside a request
 * @param details extra facts that serialise to JSON; never secrets, form values or file contents
 */
public record AccountEvent(
        String actor,
        String action,
        String target,
        Outcome outcome,
        String clientIp,
        Map<String, Object> details) {

    public static final String ANONYMOUS = "anonymous";
    public static final String SYSTEM = "system";

    public static final String SIGN_IN = "session.sign_in";
    public static final String SIGN_OUT = "session.sign_out";
    public static final String SETUP = "account.setup";
    public static final String ACCOUNT_CREATED = "account.created";
    public static final String ACCOUNT_UPDATED = "account.updated";
    public static final String ACCOUNT_DELETED = "account.deleted";
    public static final String PASSWORD_CHANGED = "account.password_changed";
    public static final String PASSWORD_RESET = "account.password_reset";
    public static final String IDENTITY_LINKED = "account.identity_linked";
    public static final String IDENTITY_UNLINKED = "account.identity_unlinked";
    public static final String KEY_CREATED = "key.created";
    public static final String KEY_REVOKED = "key.revoked";

    public enum Outcome {
        SUCCESS,
        FAILURE
    }

    public AccountEvent {
        details =
                details == null
                        ? Map.of()
                        : Collections.unmodifiableMap(new LinkedHashMap<>(details));
    }
}
