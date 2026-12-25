package stirling.software.accounts.sso;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A provider with complete settings.
 *
 * @param id the last part of the authorization and callback paths
 * @param issuer null for GitHub, which does not speak OpenID Connect
 * @param usernameClaim the claim that names an account created at the first sign-in
 */
record SsoProvider(
        String id,
        String label,
        Kind kind,
        String issuer,
        String clientId,
        String clientSecret,
        Set<String> scopes,
        String usernameClaim) {

    enum Kind {
        GOOGLE,
        GITHUB,
        /** Endpoints come from the issuer's discovery document. */
        DISCOVERED
    }

    static final String GOOGLE_ISSUER = "https://accounts.google.com";
    static final int MAX_SUBJECT_LENGTH = 255; // OpenID Connect Core 1.0, section 2

    private static final int MAX_KEY_LENGTH = 100;
    private static final Pattern GITHUB_ID = Pattern.compile("[1-9][0-9]{0,18}");

    /**
     * What identities are stored under. A subject is unique only within its issuer, so pointing an
     * existing id at another issuer must not let that issuer's subjects match the old accounts.
     */
    String identityKey() {
        if (kind == Kind.GITHUB) {
            return "github";
        }
        return issuer.length() <= MAX_KEY_LENGTH ? issuer : "sha256:" + sha256(issuer);
    }

    /** Whether anyone at all can get an account there, so that an account proves nothing. */
    boolean isPublic() {
        return kind != Kind.DISCOVERED || GOOGLE_ISSUER.equals(issuer);
    }

    /** GitHub's subject is the numeric id: a login can be given up and claimed by someone else. */
    boolean isSubject(String subject) {
        if (subject == null || subject.isBlank()) {
            return false;
        }
        return kind == Kind.GITHUB
                ? GITHUB_ID.matcher(subject).matches()
                : subject.length() <= MAX_SUBJECT_LENGTH;
    }

    @Override
    public String toString() {
        return "SsoProvider[" + id + "]";
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
