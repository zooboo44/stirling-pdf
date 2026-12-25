package stirling.software.accounts.core;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/** Every change to accounts goes through here, so the rules and the audit events hold for all. */
@Service
@ConditionalOnLogin
@RequiredArgsConstructor
@Transactional
public class AccountService {

    private static final int MAX_DISPLAY_NAME_LENGTH = 200;
    private static final int MAX_EMAIL_LENGTH = 320;

    private final AccountRepository accounts;
    private final ExternalIdentityRepository identities;
    private final ApiKeyRepository apiKeys;
    private final SpaceMemberRepository spaceMembers;
    private final PasswordEncoder passwordEncoder;
    private final AccountEvents events;
    private final ObjectProvider<AccountRemovalListener> removalListeners;
    private final Clock clock;

    /**
     * @param password null for an account that will only sign in through an external provider
     * @param role null means {@link AccountRole#MEMBER}
     */
    public record NewAccount(
            String username,
            String password,
            String displayName,
            String email,
            AccountRole role,
            boolean mustChangePassword) {}

    /** Null leaves a value as it is; an empty name or email clears it. */
    public record Changes(String displayName, String email, AccountRole role, Boolean enabled) {}

    @Transactional(readOnly = true)
    public boolean isSetupRequired() {
        return accounts.count() == 0;
    }

    @Transactional(readOnly = true)
    public List<Account> list() {
        return accounts.findAllByOrderByUsernameKeyAsc();
    }

    @Transactional(readOnly = true)
    public Account get(UUID id) {
        return accounts.findById(id).orElseThrow(AccountProblem::notFound);
    }

    public Account create(NewAccount request) {
        Account account = new Account(Usernames.requireValid(request.username()), clock.instant());
        applyProfile(account, request.displayName(), request.email());
        account.setRole(request.role() == null ? AccountRole.MEMBER : request.role());
        if (request.password() != null) {
            account.setPasswordHash(
                    passwordEncoder.encode(Passwords.requireValid(request.password())));
            account.setMustChangePassword(request.mustChangePassword());
        }
        try {
            accounts.saveAndFlush(account);
        } catch (DataIntegrityViolationException e) {
            requireDuplicate(e);
            throw new AccountProblem(
                    HttpStatus.CONFLICT, "username_taken", "That username is already in use.");
        }
        events.succeeded(
                AccountEvent.ACCOUNT_CREATED,
                account.getUsername(),
                Map.of("role", account.getRole().name()));
        return account;
    }

    /**
     * Creates a member that signs in through {@code provider}. Refused until setup has created the
     * first administrator: setup closes once any account exists, so a member created first would
     * leave the server without one for good.
     */
    public Account createExternal(
            String username, String displayName, String email, String provider, String subject) {
        if (isSetupRequired()) {
            throw new AccountProblem(
                    HttpStatus.CONFLICT, "setup_required", "Set up an administrator first.");
        }
        Account account =
                create(
                        new NewAccount(
                                username, null, displayName, email, AccountRole.MEMBER, false));
        linkIdentity(account.getId(), provider, subject);
        return account;
    }

    @Transactional(readOnly = true)
    public Optional<Account> findByIdentity(String provider, String subject) {
        return identities.findWithAccount(provider, subject).map(ExternalIdentity::getAccount);
    }

    @Transactional(readOnly = true)
    public List<ExternalIdentity> identitiesOf(UUID accountId) {
        return identities.findByAccountIdOrderByLinkedAtAsc(accountId);
    }

    public ExternalIdentity linkIdentity(UUID accountId, String provider, String subject) {
        Account account = get(accountId);
        ExternalIdentity identity =
                new ExternalIdentity(provider, subject, account, clock.instant());
        try {
            identities.saveAndFlush(identity);
        } catch (DataIntegrityViolationException e) {
            requireDuplicate(e);
            throw new AccountProblem(
                    HttpStatus.CONFLICT,
                    "identity_taken",
                    "That identity is already linked to an account.");
        }
        events.succeeded(
                AccountEvent.IDENTITY_LINKED, account.getUsername(), Map.of("provider", provider));
        return identity;
    }

    /** Also ends the account's sessions, which the identity may have opened. */
    public void unlinkIdentity(UUID accountId, UUID identityId) {
        ExternalIdentity identity =
                identities
                        .findByIdAndAccountId(identityId, accountId)
                        .orElseThrow(AccountProblem::notFound);
        Account account = lock(accountId);
        identities.delete(identity);
        account.revokeSessions();
        events.succeeded(
                AccountEvent.IDENTITY_UNLINKED,
                account.getUsername(),
                Map.of("provider", identity.getProvider()));
    }

    public Account updateProfile(UUID id, String displayName, String email) {
        return update(id, new Changes(displayName, email, null, null));
    }

    public Account update(UUID id, Changes changes) {
        List<Account> admins = accounts.lockByRole(AccountRole.ADMIN);
        Account account = lock(id);
        boolean staysActiveAdmin =
                (changes.role() == null || changes.role() == AccountRole.ADMIN)
                        && !Boolean.FALSE.equals(changes.enabled());
        if (!staysActiveAdmin) {
            requireAnotherAdmin(admins, account);
        }

        List<String> changed = new ArrayList<>();
        applyProfile(account, changes.displayName(), changes.email());
        if (changes.displayName() != null) {
            changed.add("displayName");
        }
        if (changes.email() != null) {
            changed.add("email");
        }
        Map<String, Object> details = new LinkedHashMap<>();
        if (changes.role() != null && changes.role() != account.getRole()) {
            account.setRole(changes.role());
            changed.add("role");
            details.put("role", changes.role().name());
        }
        if (changes.enabled() != null && changes.enabled() != account.isEnabled()) {
            account.setEnabled(changes.enabled());
            // Otherwise a session from before would work again once the account is re-enabled.
            account.revokeSessions();
            changed.add("enabled");
            details.put("enabled", changes.enabled());
        }
        if (!changed.isEmpty()) {
            details.put("changed", changed);
            events.succeeded(AccountEvent.ACCOUNT_UPDATED, account.getUsername(), details);
        }
        return account;
    }

    public void delete(UUID id) {
        List<Account> admins = accounts.lockByRole(AccountRole.ADMIN);
        Account account = lock(id);
        requireAnotherAdmin(admins, account);
        removalListeners.orderedStream().forEach(listener -> listener.beforeRemoval(account));
        accounts.flush();
        apiKeys.deleteByAccountId(id);
        identities.deleteByAccountId(id);
        spaceMembers.deleteByAccountId(id);
        accounts.delete(account);
        events.succeeded(AccountEvent.ACCOUNT_DELETED, account.getUsername(), Map.of());
    }

    /**
     * Sets a password for someone else: they must replace it at their next sign-in. Clears a
     * lockout, ends their sessions and deletes their API keys, so whoever had the account is out.
     */
    public void resetPassword(UUID id, String password) {
        Account account = lock(id);
        storePassword(account, password, true);
        accounts.flush();
        int keys = apiKeys.deleteByAccountId(id);
        events.succeeded(
                AccountEvent.PASSWORD_RESET, account.getUsername(), Map.of("keysRevoked", keys));
    }

    /**
     * The caller has checked the current password. Ends every session, the current one included.
     */
    public Account changePassword(UUID id, String password) {
        Account account = lock(id);
        storePassword(account, password, false);
        events.succeeded(AccountEvent.PASSWORD_CHANGED, account.getUsername(), Map.of());
        return account;
    }

    public void recordSignIn(UUID id) {
        accounts.updateLastSignInAt(id, clock.instant());
    }

    private void storePassword(Account account, String password, boolean mustChange) {
        account.setPasswordHash(passwordEncoder.encode(Passwords.requireValid(password)));
        account.setMustChangePassword(mustChange);
        account.setFailedAttempts(0);
        account.setLockedUntil(null);
        account.revokeSessions();
    }

    private Account lock(UUID id) {
        return accounts.lockById(id).orElseThrow(AccountProblem::notFound);
    }

    /**
     * @param admins every administrator row, already locked, so two administrators cannot remove
     *     each other at the same moment
     */
    private static void requireAnotherAdmin(List<Account> admins, Account account) {
        boolean another =
                admins.stream()
                        .anyMatch(
                                admin ->
                                        admin.isActiveAdmin()
                                                && !admin.getId().equals(account.getId()));
        if (account.isActiveAdmin() && !another) {
            throw new AccountProblem(
                    HttpStatus.CONFLICT,
                    "last_admin",
                    "The last enabled administrator cannot be demoted, disabled or deleted.");
        }
    }

    // Any other cause is a fault of the server and must not pass for an answer about the name.
    private static void requireDuplicate(DataIntegrityViolationException failure) {
        if (!(failure.getCause() instanceof ConstraintViolationException violation)
                || violation.getKind() != ConstraintViolationException.ConstraintKind.UNIQUE) {
            throw failure;
        }
    }

    private static void applyProfile(Account account, String displayName, String email) {
        if (displayName != null) {
            account.setDisplayName(
                    text(displayName, MAX_DISPLAY_NAME_LENGTH, "display_name_length"));
        }
        if (email != null) {
            account.setEmail(text(email, MAX_EMAIL_LENGTH, "email_length"));
        }
    }

    private static String text(String value, int maxLength, String code) {
        String stripped = value.strip();
        if (stripped.length() > maxLength) {
            throw new AccountProblem(
                    HttpStatus.BAD_REQUEST, code, "Use at most " + maxLength + " characters.");
        }
        return stripped.isEmpty() ? null : stripped;
    }
}
