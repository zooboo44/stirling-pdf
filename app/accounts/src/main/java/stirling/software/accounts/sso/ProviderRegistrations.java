package stirling.software.accounts.sso;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrations;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import stirling.software.accounts.core.ConditionalOnLogin;

/**
 * Turns settings into client registrations at the first sign-in through each provider, so one that
 * is down cannot keep the application from starting. A discovery document is fetched until it
 * succeeds once and then kept until restart.
 *
 * <p>Deliberately not a {@code ClientRegistrationRepository}: a bean of that type makes Spring Boot
 * add an in-memory store of access tokens.
 */
@Slf4j
@Component
@ConditionalOnLogin
@RequiredArgsConstructor
class ProviderRegistrations {

    /**
     * How long a failure is remembered. Anyone can request the sign-in address, and each attempt
     * may hold a thread until the provider times out.
     */
    static final Duration RETRY_AFTER = Duration.ofSeconds(10);

    private final SsoProviders providers;
    private final PublicAddress address;
    private final Clock clock;
    private final Map<String, Resolution> resolutions = new ConcurrentHashMap<>();

    /**
     * @throws SsoRefusal if there is no such provider or it cannot be reached
     */
    ClientRegistration get(String id) {
        SsoProvider provider =
                providers.find(id).orElseThrow(() -> new SsoRefusal(SsoError.PROVIDER_UNKNOWN));
        return resolutions.computeIfAbsent(id, key -> new Resolution()).get(provider);
    }

    private ClientRegistration build(SsoProvider provider) {
        ClientRegistration.Builder builder =
                switch (provider.kind()) {
                    case GOOGLE -> CommonOAuth2Provider.GOOGLE.getBuilder(provider.id());
                    case GITHUB -> CommonOAuth2Provider.GITHUB.getBuilder(provider.id());
                    case DISCOVERED ->
                            ClientRegistrations.fromOidcIssuerLocation(provider.issuer())
                                    .registrationId(provider.id());
                };
        return builder.clientName(provider.label())
                .clientId(provider.clientId())
                .clientSecret(provider.clientSecret())
                .scope(provider.scopes())
                .redirectUri(address.callbackTemplate())
                .clientSettings(
                        ClientRegistration.ClientSettings.builder().requireProofKey(true).build())
                .build();
    }

    private final class Resolution {

        private ClientRegistration registration;
        private Instant failedAt;

        synchronized ClientRegistration get(SsoProvider provider) {
            if (registration != null) {
                return registration;
            }
            if (failedAt != null && clock.instant().isBefore(failedAt.plus(RETRY_AFTER))) {
                throw new SsoRefusal(SsoError.PROVIDER_UNAVAILABLE);
            }
            try {
                registration = build(provider);
                return registration;
            } catch (RuntimeException e) {
                failedAt = clock.instant();
                log.warn(
                        "Cannot use sign-in provider {}: {}",
                        provider.id(),
                        NestedExceptionUtils.getMostSpecificCause(e).toString());
                throw new SsoRefusal(SsoError.PROVIDER_UNAVAILABLE);
            }
        }
    }
}
