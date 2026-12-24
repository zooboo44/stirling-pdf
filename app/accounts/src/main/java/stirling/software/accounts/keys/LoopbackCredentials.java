package stirling.software.accounts.keys;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountPrincipal;
import stirling.software.accounts.core.AccountRepository;
import stirling.software.accounts.core.ConditionalOnLogin;

/**
 * Credentials the application uses to call its own endpoints on behalf of an account. They live
 * only in this process: nothing may store them or return them from an endpoint.
 */
@Component
@ConditionalOnLogin
@RequiredArgsConstructor
class LoopbackCredentials {

    static final String PREFIX = "loopback_";

    // Stands for the background calls that no account is behind.
    private static final UUID INTERNAL = new UUID(0, 0);

    private final AccountRepository accounts;
    private final Map<UUID, String> secretByOwner = new ConcurrentHashMap<>();
    private final Map<String, UUID> ownerByHash = new ConcurrentHashMap<>();

    String forAccount(UUID accountId) {
        return secretByOwner.computeIfAbsent(accountId, this::issue);
    }

    String forInternalCalls() {
        return secretByOwner.computeIfAbsent(INTERNAL, this::issue);
    }

    /** Empty for an unknown secret and for a secret of a disabled or deleted account. */
    Optional<AccountPrincipal> authenticate(String secret) {
        UUID owner = ownerByHash.get(SecretHash.of(secret));
        if (owner == null) {
            return Optional.empty();
        }
        if (owner.equals(INTERNAL)) {
            return Optional.of(AccountPrincipal.internal());
        }
        return accounts.findById(owner)
                .filter(Account::isEnabled)
                .map(account -> AccountPrincipal.forKey(account, AccountPrincipal.Via.LOOPBACK));
    }

    private String issue(UUID owner) {
        String secret = SecretHash.newSecret(PREFIX);
        ownerByHash.put(SecretHash.of(secret), owner);
        return secret;
    }
}
