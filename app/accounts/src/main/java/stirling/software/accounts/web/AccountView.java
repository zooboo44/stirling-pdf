package stirling.software.accounts.web;

import java.time.Instant;
import java.util.UUID;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountRole;

/** An account as its owner and administrators see it. */
record AccountView(
        UUID id,
        String username,
        String displayName,
        String email,
        AccountRole role,
        boolean enabled,
        boolean locked,
        boolean hasPassword,
        boolean mustChangePassword,
        Instant createdAt,
        Instant lastSignInAt) {

    static AccountView of(Account account, Instant now) {
        return new AccountView(
                account.getId(),
                account.getUsername(),
                account.getDisplayName(),
                account.getEmail(),
                account.getRole(),
                account.isEnabled(),
                account.isLockedAt(now),
                account.getPasswordHash() != null,
                account.isMustChangePassword(),
                account.getCreatedAt(),
                account.getLastSignInAt());
    }
}
