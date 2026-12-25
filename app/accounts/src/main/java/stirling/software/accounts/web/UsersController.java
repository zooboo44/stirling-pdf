package stirling.software.accounts.web;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.AccountRole;
import stirling.software.accounts.core.AccountService;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.core.CurrentAccount;

/** Administrators only, enforced for the whole path by {@link SecurityConfiguration}. */
@RestController
@ConditionalOnLogin
@RequestMapping("/api/v1/accounts/users")
@RequiredArgsConstructor
class UsersController {

    private final AccountService accounts;
    private final CurrentAccount currentAccount;
    private final Clock clock;

    /**
     * @param password null for an account that will only sign in through a provider
     * @param mustChangePassword null means true
     */
    record NewUser(
            String username,
            String password,
            String displayName,
            String email,
            AccountRole role,
            Boolean mustChangePassword) {

        @Override
        public String toString() {
            return "NewUser[" + username + "]";
        }
    }

    record NewPassword(String password) {

        @Override
        public String toString() {
            return "NewPassword[]";
        }
    }

    @GetMapping
    List<AccountView> list() {
        Instant now = clock.instant();
        return accounts.list().stream().map(account -> AccountView.of(account, now)).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    AccountView create(@RequestBody NewUser user) {
        currentAccount.requireSession();
        return AccountView.of(
                accounts.create(
                        new AccountService.NewAccount(
                                user.username(),
                                user.password(),
                                user.displayName(),
                                user.email(),
                                user.role(),
                                !Boolean.FALSE.equals(user.mustChangePassword()))),
                clock.instant());
    }

    @PatchMapping("/{id}")
    AccountView update(@PathVariable UUID id, @RequestBody AccountService.Changes changes) {
        currentAccount.requireSession();
        return AccountView.of(accounts.update(id, changes), clock.instant());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        currentAccount.requireSession();
        accounts.delete(id);
    }

    @PostMapping("/{id}/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resetPassword(@PathVariable UUID id, @RequestBody NewPassword request) {
        currentAccount.requireSession();
        accounts.resetPassword(id, request.password());
    }
}
