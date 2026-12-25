package stirling.software.accounts.sso;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.AccountService;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.core.CurrentAccount;
import stirling.software.accounts.core.ExternalIdentity;

/**
 * The only way to attach a provider identity to an account that already exists. Administrators
 * only: the browser and API-key chains both restrict everything under {@code
 * /api/v1/accounts/users}.
 */
@RestController
@ConditionalOnLogin
@RequestMapping("/api/v1/accounts/users/{accountId}/identities")
@RequiredArgsConstructor
class IdentitiesController {

    private final AccountService accounts;
    private final SsoProviders providers;
    private final CurrentAccount currentAccount;

    record NewIdentity(String provider, String subject) {}

    /**
     * @param provider the provider's id, or the issuer the identity was stored under if no provider
     *     in the current settings uses that issuer
     */
    record IdentityView(UUID id, String provider, String label, String subject, Instant linkedAt) {}

    @GetMapping
    List<IdentityView> list(@PathVariable UUID accountId) {
        accounts.get(accountId);
        return accounts.identitiesOf(accountId).stream().map(this::view).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    IdentityView link(@PathVariable UUID accountId, @RequestBody NewIdentity identity) {
        currentAccount.requireSession();
        SsoProvider provider =
                providers
                        .find(identity.provider())
                        .orElseThrow(
                                () ->
                                        new AccountProblem(
                                                HttpStatus.BAD_REQUEST,
                                                "provider_unknown",
                                                "That sign-in provider is not in use."));
        String subject = identity.subject() == null ? null : identity.subject().strip();
        if (!provider.isSubject(subject)) {
            throw new AccountProblem(
                    HttpStatus.BAD_REQUEST,
                    "subject_invalid",
                    provider.kind() == SsoProvider.Kind.GITHUB
                            ? "Enter the numeric GitHub user id, not the login."
                            : "Enter the subject the provider uses for this person.");
        }
        return view(accounts.linkIdentity(accountId, provider.identityKey(), subject));
    }

    @DeleteMapping("/{identityId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unlink(@PathVariable UUID accountId, @PathVariable UUID identityId) {
        currentAccount.requireSession();
        accounts.unlinkIdentity(accountId, identityId);
    }

    private IdentityView view(ExternalIdentity identity) {
        Optional<SsoProvider> provider = providers.findByIdentityKey(identity.getProvider());
        return new IdentityView(
                identity.getId(),
                provider.map(SsoProvider::id).orElse(identity.getProvider()),
                provider.map(SsoProvider::label).orElse(identity.getProvider()),
                identity.getSubject(),
                identity.getLinkedAt());
    }
}
