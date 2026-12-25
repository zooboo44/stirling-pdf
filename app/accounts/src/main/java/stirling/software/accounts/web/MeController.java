package stirling.software.accounts.web;

import java.time.Clock;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountPrincipal;
import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.AccountService;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.core.CurrentAccount;
import stirling.software.accounts.core.Passwords;

@RestController
@ConditionalOnLogin
@RequestMapping("/api/v1/accounts/me")
@RequiredArgsConstructor
class MeController {

    private final AccountService accounts;
    private final SignInService signIn;
    private final SignInSessions sessions;
    private final CurrentAccount currentAccount;
    private final Clock clock;

    record ProfileChanges(String displayName, String email) {}

    record PasswordChange(String currentPassword, String newPassword) {

        @Override
        public String toString() {
            return "PasswordChange[]";
        }
    }

    @GetMapping
    AccountView me() {
        return AccountView.of(currentAccount.require(), clock.instant());
    }

    @PatchMapping
    AccountView updateProfile(@RequestBody ProfileChanges changes) {
        currentAccount.requireSession();
        Account account =
                accounts.updateProfile(
                        currentAccount.requireId(), changes.displayName(), changes.email());
        return AccountView.of(account, clock.instant());
    }

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(
            @RequestBody PasswordChange change,
            HttpServletRequest request,
            HttpServletResponse response) {
        currentAccount.requireSession();
        Account account = currentAccount.require();
        if (account.getPasswordHash() == null) {
            throw new AccountProblem(
                    HttpStatus.CONFLICT,
                    "no_password",
                    "This account has no password; an administrator can set one.");
        }
        Passwords.requireValid(change.newPassword());
        if (!signIn.confirm(account, change.currentPassword())) {
            throw new AccountProblem(
                    HttpStatus.BAD_REQUEST,
                    "current_password_wrong",
                    "The current password is not correct.");
        }
        if (change.newPassword().equals(change.currentPassword())) {
            throw new AccountProblem(
                    HttpStatus.BAD_REQUEST,
                    "password_unchanged",
                    "Choose a password different from the current one.");
        }
        Account updated = accounts.changePassword(account.getId(), change.newPassword());
        boolean hasSession =
                currentAccount
                        .principal()
                        .filter(principal -> principal.via() == AccountPrincipal.Via.SESSION)
                        .isPresent();
        if (hasSession) {
            sessions.renew(updated, request, response);
        }
    }
}
