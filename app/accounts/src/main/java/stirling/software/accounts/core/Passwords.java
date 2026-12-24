package stirling.software.accounts.core;

import org.springframework.http.HttpStatus;

public final class Passwords {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 128;

    private Passwords() {}

    /**
     * Returns the password unchanged.
     *
     * @throws AccountProblem if the length is out of range
     */
    public static String requireValid(String password) {
        int length = password == null ? 0 : password.codePointCount(0, password.length());
        if (length < MIN_LENGTH || length > MAX_LENGTH) {
            throw new AccountProblem(
                    HttpStatus.BAD_REQUEST,
                    "password_length",
                    "Passwords need " + MIN_LENGTH + " to " + MAX_LENGTH + " characters.");
        }
        return password;
    }
}
