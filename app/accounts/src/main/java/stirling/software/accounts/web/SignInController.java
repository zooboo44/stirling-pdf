package stirling.software.accounts.web;

import java.time.Clock;
import java.util.List;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.AccountService;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.common.model.ApplicationProperties;

@RestController
@ConditionalOnLogin
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
class SignInController {

    private final AccountService accounts;
    private final SignInService signIn;
    private final SignInSessions sessions;
    private final SetupService setup;
    private final ObjectProvider<SignInProviderSource> providerSources;
    private final ApplicationProperties properties;
    private final Clock clock;

    record Status(boolean setupRequired, boolean passwordSignIn, List<SignInProvider> providers) {}

    record Setup(String code, String username, String password) {

        @Override
        public String toString() {
            return "Setup[" + username + "]";
        }
    }

    record Credentials(String username, String password) {

        @Override
        public String toString() {
            return "Credentials[" + username + "]";
        }
    }

    @GetMapping("/status")
    Status status() {
        return new Status(
                accounts.isSetupRequired(),
                properties.getSecurity().isUserPass(),
                providerSources
                        .orderedStream()
                        .flatMap(source -> source.providers().stream())
                        .toList());
    }

    @PostMapping("/setup")
    @ResponseStatus(HttpStatus.CREATED)
    AccountView setUp(@RequestBody Setup request) {
        Account admin = setup.setUp(request.code(), request.username(), request.password());
        return AccountView.of(admin, clock.instant());
    }

    @PostMapping("/session")
    AccountView signIn(
            @RequestBody Credentials credentials,
            HttpServletRequest request,
            HttpServletResponse response) {
        if (!properties.getSecurity().isUserPass()) {
            throw new AccountProblem(
                    HttpStatus.FORBIDDEN,
                    "password_sign_in_off",
                    "This server does not accept passwords.");
        }
        Account account = signIn.signIn(credentials.username(), credentials.password());
        sessions.open(account, "password", request, response);
        return AccountView.of(accounts.get(account.getId()), clock.instant());
    }

    @DeleteMapping("/session")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void signOut(HttpServletRequest request, HttpServletResponse response) {
        sessions.close(request, response);
    }
}
