package stirling.software.accounts.keys;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.AccountPrincipal;
import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.ApiKey;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.core.CurrentAccount;

@RestController
@ConditionalOnLogin
@RequestMapping("/api/v1/accounts/me/keys")
@RequiredArgsConstructor
class ApiKeyController {

    private final ApiKeyService apiKeys;
    private final CurrentAccount currentAccount;

    record NewKey(String label, Instant expiresAt) {}

    record KeyView(
            UUID id,
            String label,
            String prefix,
            Instant createdAt,
            Instant lastUsedAt,
            Instant expiresAt) {

        static KeyView of(ApiKey key) {
            return new KeyView(
                    key.getId(),
                    key.getLabel(),
                    key.getPrefix(),
                    key.getCreatedAt(),
                    key.getLastUsedAt(),
                    key.getExpiresAt());
        }
    }

    record CreatedKeyView(
            UUID id,
            String label,
            String prefix,
            Instant createdAt,
            Instant expiresAt,
            String key) {}

    @GetMapping
    List<KeyView> list() {
        return apiKeys.list(currentAccount.requireId()).stream().map(KeyView::of).toList();
    }

    @PostMapping
    ResponseEntity<CreatedKeyView> create(@RequestBody NewKey request) {
        requireSession();
        ApiKeyService.CreatedKey created =
                apiKeys.create(currentAccount.requireId(), request.label(), request.expiresAt());
        ApiKey key = created.key();
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(
                        new CreatedKeyView(
                                key.getId(),
                                key.getLabel(),
                                key.getPrefix(),
                                key.getCreatedAt(),
                                key.getExpiresAt(),
                                created.secret()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable UUID id) {
        apiKeys.revoke(currentAccount.requireId(), id);
    }

    // A leaked key could otherwise mint others that outlive its expiry or revocation.
    private void requireSession() {
        boolean session =
                currentAccount
                        .principal()
                        .filter(principal -> principal.via() == AccountPrincipal.Via.SESSION)
                        .isPresent();
        if (!session) {
            throw new AccountProblem(
                    HttpStatus.FORBIDDEN,
                    "session_required",
                    "An API key cannot create another; sign in to do that.");
        }
    }
}
