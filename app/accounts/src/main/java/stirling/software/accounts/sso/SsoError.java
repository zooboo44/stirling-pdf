package stirling.software.accounts.sso;

import java.util.Arrays;
import java.util.Locale;

/**
 * Why a sign-in through a provider was refused. The code reaches the sign-in screen as {@code
 * /login?error=<code>}, which chooses the wording, so a constant must not be renamed on its own.
 */
enum SsoError {
    /** The person cancelled, or the provider's own rules turned them away. */
    ACCESS_DENIED,
    ACCOUNT_DISABLED,
    /** The username would be an email address the provider says it has not verified. */
    EMAIL_UNVERIFIED,
    PROVIDER_UNAVAILABLE,
    PROVIDER_UNKNOWN,
    REGISTRATION_BLOCKED,
    SETUP_REQUIRED,
    /** The answer does not belong to a sign-in started in this browser session. */
    SIGN_IN_EXPIRED,
    SIGN_IN_FAILED,
    USERNAME_INVALID,
    USERNAME_MISSING,
    USERNAME_RESERVED,
    USERNAME_TAKEN;

    String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** {@link #SIGN_IN_FAILED} for a code that is not listed here. */
    static SsoError fromCode(String code) {
        return Arrays.stream(values())
                .filter(error -> error.code().equals(code))
                .findFirst()
                .orElse(SIGN_IN_FAILED);
    }
}
