package stirling.software.accounts.web;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AccountEvents;
import stirling.software.accounts.core.AccountRepository;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.common.model.ApplicationProperties;

/** Counts failed passwords and applies the lockout. */
@Component
@ConditionalOnLogin
@RequiredArgsConstructor
class PasswordAttempts {

    private final AccountRepository accounts;
    private final AccountEvents events;
    private final ApplicationProperties properties;
    private final Clock clock;

    /**
     * Decides an attempt under a lock on the account, so guesses sent in parallel are counted one
     * after another and none slips past the limit.
     *
     * @param matchedHash the stored hash the password matched, or null if it was wrong
     * @param action published with the failure event
     * @return the account, or empty if the attempt is refused
     */
    @Transactional
    public Optional<Account> settle(UUID accountId, String matchedHash, String action) {
        Optional<Account> found = accounts.lockById(accountId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Account account = found.get();
        Instant now = clock.instant();
        String refusal = refusal(account, matchedHash, now);
        if (refusal == null) {
            account.setFailedAttempts(0);
            account.setLockedUntil(null);
            return found;
        }
        boolean lockedNow = refusal.equals("wrong_password") && countFailure(account, now);
        events.publish(
                account.getUsername(),
                action,
                account.getUsername(),
                AccountEvent.Outcome.FAILURE,
                Map.of("method", "password", "reason", refusal, "locked", lockedNow));
        return Optional.empty();
    }

    private String refusal(Account account, String matchedHash, Instant now) {
        if (!account.isEnabled()) {
            return "disabled";
        }
        if (properties.getSecurity().getLoginAttemptCount() > 0 && account.isLockedAt(now)) {
            return "locked";
        }
        // Compared again because the password may have been replaced while the hash was checked.
        return matchedHash != null && matchedHash.equals(account.getPasswordHash())
                ? null
                : "wrong_password";
    }

    private boolean countFailure(Account account, Instant now) {
        int limit = properties.getSecurity().getLoginAttemptCount();
        if (limit <= 0) {
            return false;
        }
        int failures = account.getFailedAttempts() + 1;
        if (failures < limit) {
            account.setFailedAttempts(failures);
            return false;
        }
        account.setFailedAttempts(0);
        account.setLockedUntil(
                now.plus(Duration.ofMinutes(properties.getSecurity().getLoginResetTimeMinutes())));
        return true;
    }
}
