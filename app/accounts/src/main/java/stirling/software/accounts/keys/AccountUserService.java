package stirling.software.accounts.keys;

import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountPrincipal;
import stirling.software.accounts.core.AccountRepository;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.core.CurrentAccount;
import stirling.software.accounts.core.Usernames;
import stirling.software.common.model.enumeration.Role;
import stirling.software.common.service.UserServiceInterface;

/** Answers the rest of the application's questions about users. */
@Service
@ConditionalOnLogin
@RequiredArgsConstructor
public class AccountUserService implements UserServiceInterface {

    private final AccountRepository accounts;
    private final CurrentAccount currentAccount;
    private final LoopbackCredentials loopbackCredentials;

    /**
     * A credential for calls the application makes to itself, not one of the user's API keys. Null
     * if there is no such enabled account.
     */
    @Override
    public String getApiKeyForUser(String username) {
        if (Role.INTERNAL_API_USER.getRoleId().equals(username)) {
            return loopbackCredentials.forInternalCalls();
        }
        return accounts.findByUsernameKey(Usernames.key(username))
                .filter(Account::isEnabled)
                .map(account -> loopbackCredentials.forAccount(account.getId()))
                .orElse(null);
    }

    @Override
    public String getCurrentUsername() {
        return currentAccount.principal().map(AccountPrincipal::username).orElse(null);
    }

    /** Always null: only hashes of API keys are kept, and a loopback credential must not leave. */
    @Override
    public String getCurrentUserApiKey() {
        return null;
    }

    @Override
    public long getTotalUsersCount() {
        return accounts.count();
    }

    @Override
    public boolean usernameExists(String username) {
        return accounts.findByUsernameKey(Usernames.key(username))
                .filter(account -> account.getUsername().equals(username))
                .isPresent();
    }

    @Override
    public boolean isCurrentUserAdmin() {
        return currentAccount.isAdmin();
    }

    @Override
    public boolean isCurrentUserFirstLogin() {
        return currentAccount.principal().filter(AccountPrincipal::firstSession).isPresent();
    }
}
