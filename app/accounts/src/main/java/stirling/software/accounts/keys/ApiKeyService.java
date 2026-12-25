package stirling.software.accounts.keys;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AccountEvents;
import stirling.software.accounts.core.AccountPrincipal;
import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.AccountService;
import stirling.software.accounts.core.ApiKey;
import stirling.software.accounts.core.ApiKeyRepository;
import stirling.software.accounts.core.ConditionalOnLogin;

@Service
@ConditionalOnLogin
@RequiredArgsConstructor
@Transactional
public class ApiKeyService {

    static final String KEY_PREFIX = "pdfk_";

    private static final int SHOWN_CHARACTERS = KEY_PREFIX.length() + 8;
    private static final int MAX_LABEL_LENGTH = 100;

    // Saves a write per request when a key is used in a tight loop.
    private static final Duration LAST_USED_PRECISION = Duration.ofMinutes(1);

    private final ApiKeyRepository apiKeys;
    private final AccountService accounts;
    private final AccountEvents events;
    private final Clock clock;

    /**
     * @param secret the only time the whole key is available
     */
    public record CreatedKey(ApiKey key, String secret) {}

    @Transactional(readOnly = true)
    public List<ApiKey> list(UUID accountId) {
        return apiKeys.findByAccountIdOrderByCreatedAtDesc(accountId);
    }

    /**
     * @param expiresAt null for a key that does not expire
     */
    public CreatedKey create(UUID accountId, String label, Instant expiresAt) {
        String name = label == null ? "" : label.strip();
        if (name.isEmpty() || name.length() > MAX_LABEL_LENGTH) {
            throw new AccountProblem(
                    HttpStatus.BAD_REQUEST,
                    "key_label_invalid",
                    "Give the key a label of up to " + MAX_LABEL_LENGTH + " characters.");
        }
        Instant now = clock.instant();
        if (expiresAt != null && !expiresAt.isAfter(now)) {
            throw new AccountProblem(
                    HttpStatus.BAD_REQUEST,
                    "key_expiry_past",
                    "The expiry date must be in the future.");
        }
        Account account = accounts.get(accountId);
        String secret = SecretHash.newSecret(KEY_PREFIX);
        ApiKey key =
                apiKeys.save(
                        new ApiKey(
                                account,
                                name,
                                secret.substring(0, SHOWN_CHARACTERS),
                                SecretHash.of(secret),
                                now,
                                expiresAt));
        events.succeeded(
                AccountEvent.KEY_CREATED,
                account.getUsername(),
                Map.of("label", name, "prefix", key.getPrefix()));
        return new CreatedKey(key, secret);
    }

    /**
     * @throws AccountProblem 404 if the key is missing or belongs to another account
     */
    public void revoke(UUID accountId, UUID keyId) {
        ApiKey key =
                apiKeys.findByIdAndAccountId(keyId, accountId)
                        .orElseThrow(AccountProblem::notFound);
        apiKeys.delete(key);
        events.succeeded(
                AccountEvent.KEY_REVOKED,
                key.getAccount().getUsername(),
                Map.of("label", key.getLabel(), "prefix", key.getPrefix()));
    }

    /**
     * Empty for an unknown or expired key, and for a key of an account that is disabled or has to
     * choose a new password.
     */
    public Optional<AccountPrincipal> authenticate(String secret) {
        Instant now = clock.instant();
        Optional<ApiKey> valid =
                apiKeys.findWithAccount(SecretHash.of(secret))
                        .filter(key -> !key.isExpiredAt(now))
                        .filter(key -> key.getAccount().isEnabled())
                        .filter(key -> !key.getAccount().isMustChangePassword());
        valid.filter(key -> isStale(key.getLastUsedAt(), now))
                .ifPresent(key -> apiKeys.updateLastUsedAt(key.getId(), now));
        return valid.map(
                key -> AccountPrincipal.forKey(key.getAccount(), AccountPrincipal.Via.API_KEY));
    }

    private static boolean isStale(Instant lastUsedAt, Instant now) {
        return lastUsedAt == null || lastUsedAt.plus(LAST_USED_PRECISION).isBefore(now);
    }
}
