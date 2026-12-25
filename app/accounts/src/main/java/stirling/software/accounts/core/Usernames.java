package stirling.software.accounts.core;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;

import stirling.software.common.service.UserServiceInterface;

public final class Usernames {

    public static final int MAX_LENGTH = 100;

    // Usernames become folder names (saved signatures) and the part of a job key before ':', so
    // separators are out, as is a trailing dot, which Windows drops from a folder name.
    private static final Pattern ALLOWED =
            Pattern.compile("[\\p{L}\\p{N}](?:[\\p{L}\\p{N}._@+-]*[\\p{L}\\p{N}_])?");

    // Names the rest of the application gives a meaning of its own.
    private static final Set<String> RESERVED =
            Set.of(
                    key(AccountEvent.ANONYMOUS),
                    key("anonymousUser"),
                    key("ALL_USERS"),
                    key("system"),
                    key(UserServiceInterface.INTERNAL_USER));

    private Usernames() {}

    /** The form in which names are compared. Null gives an empty key, which matches no account. */
    public static String key(String username) {
        if (username == null) {
            return "";
        }
        return Normalizer.normalize(username.strip(), Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT);
    }

    /**
     * Returns the name as it should be stored.
     *
     * @throws AccountProblem if the name is not usable
     */
    public static String requireValid(String username) {
        String name =
                username == null
                        ? ""
                        : Normalizer.normalize(username.strip(), Normalizer.Form.NFKC);
        if (name.length() > MAX_LENGTH || !ALLOWED.matcher(name).matches()) {
            throw new AccountProblem(
                    HttpStatus.BAD_REQUEST,
                    "username_invalid",
                    "Use up to "
                            + MAX_LENGTH
                            + " letters, digits or . _ @ + - characters, starting with a letter or"
                            + " digit.");
        }
        if (RESERVED.contains(key(name))) {
            throw new AccountProblem(
                    HttpStatus.BAD_REQUEST, "username_reserved", "That username is reserved.");
        }
        return name;
    }
}
