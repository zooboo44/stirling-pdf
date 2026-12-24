package stirling.software.accounts.web;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AccountEvents;
import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.AccountRepository;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.core.Passwords;
import stirling.software.accounts.core.Usernames;

/**
 * Checks a username and password. Every refusal looks the same to the caller and costs one hash, so
 * neither the answer nor its timing tells whether an account exists, is locked or is disabled.
 */
@Service
@ConditionalOnLogin
class SignInService {

    private final AccountRepository accounts;
    private final PasswordEncoder passwordEncoder;
    private final PasswordAttempts attempts;
    private final AccountEvents events;
    private final String decoyHash;

    SignInService(
            AccountRepository accounts,
            PasswordEncoder passwordEncoder,
            PasswordAttempts attempts,
            AccountEvents events) {
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
        this.attempts = attempts;
        this.events = events;
        this.decoyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /**
     * @throws AccountProblem 401 for every kind of failure
     */
    Account signIn(String username, String password) {
        Optional<Account> candidate = accounts.findByUsernameKey(Usernames.key(username));
        String hash = candidate.map(Account::getPasswordHash).orElse(null);
        boolean matches = matches(password, hash);
        if (candidate.isEmpty()) {
            events.publish(
                    AccountEvent.ANONYMOUS,
                    AccountEvent.SIGN_IN,
                    null,
                    AccountEvent.Outcome.FAILURE,
                    Map.of("method", "password", "reason", "unknown_account"));
            throw refused();
        }
        return attempts.settle(candidate.get().getId(), matches ? hash : null, AccountEvent.SIGN_IN)
                .orElseThrow(SignInService::refused);
    }

    /**
     * Confirms the password of someone already signed in. Failures count towards the lockout, so a
     * stolen session cannot be used to guess it.
     */
    boolean confirm(Account account, String password) {
        String hash = account.getPasswordHash();
        boolean matches = matches(password, hash);
        return attempts.settle(
                        account.getId(), matches ? hash : null, AccountEvent.PASSWORD_CHANGED)
                .isPresent();
    }

    private boolean matches(String password, String hash) {
        boolean usable = password != null && password.length() <= 2 * Passwords.MAX_LENGTH;
        boolean matches =
                passwordEncoder.matches(usable ? password : "", hash != null ? hash : decoyHash);
        return usable && hash != null && matches;
    }

    private static AccountProblem refused() {
        return new AccountProblem(
                HttpStatus.UNAUTHORIZED,
                "sign_in_failed",
                "The username or password is not correct, or the account cannot sign in.");
    }
}
