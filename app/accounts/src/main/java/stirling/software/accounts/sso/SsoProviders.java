package stirling.software.accounts.sso;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.security.oauth2.core.oidc.OidcScopes;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import lombok.extern.slf4j.Slf4j;

import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.web.SignInProvider;
import stirling.software.accounts.web.SignInProviderSource;
import stirling.software.common.model.ApplicationProperties;
import stirling.software.common.model.ApplicationProperties.Security.OAUTH2;
import stirling.software.common.model.enumeration.UsernameAttribute;
import stirling.software.common.model.oauth2.Provider;

/**
 * The providers in {@code security.oauth2}, read once at startup without contacting any of them.
 * Empty while that section is disabled or {@code security.loginMethod} rules it out.
 */
@Slf4j
@Component
@ConditionalOnLogin
class SsoProviders implements SignInProviderSource {

    private static final String SECTION = "security.oauth2";
    private static final String GOOGLE_ISSUER = "https://accounts.google.com";
    private static final String DISCOVERY_PATH = "/.well-known/openid-configuration";

    private final Map<String, SsoProvider> byId = new LinkedHashMap<>();

    SsoProviders(ApplicationProperties properties) {
        ApplicationProperties.Security security = properties.getSecurity();
        if (!isActive(security)) {
            return;
        }
        OAUTH2 settings = security.getOauth2();
        keycloak(settings.getClient().getKeycloak()).ifPresent(this::add);
        google(settings.getClient().getGoogle()).ifPresent(this::add);
        gitHub(settings.getClient().getGithub()).ifPresent(this::add);
        generic(settings).ifPresent(this::add);
        if (byId.isEmpty()) {
            log.warn("{} is enabled but describes no usable provider", SECTION);
        }
    }

    boolean isEmpty() {
        return byId.isEmpty();
    }

    Optional<SsoProvider> find(String id) {
        return Optional.ofNullable(id).map(byId::get);
    }

    Optional<SsoProvider> findByIdentityKey(String key) {
        return byId.values().stream()
                .filter(provider -> provider.identityKey().equals(key))
                .findFirst();
    }

    @Override
    public List<SignInProvider> providers() {
        return byId.values().stream()
                .map(provider -> new SignInProvider(provider.id(), provider.label()))
                .toList();
    }

    // isOauth2Active() rules out "normal" but not "saml2".
    private static boolean isActive(ApplicationProperties.Security security) {
        return security.isOauth2Active()
                && !ApplicationProperties.Security.LoginMethods.SAML2
                        .toString()
                        .equalsIgnoreCase(security.getLoginMethod());
    }

    private void add(SsoProvider provider) {
        if (byId.putIfAbsent(provider.id(), provider) != null) {
            log.warn(
                    "Skipping the provider in {}: {}.client.{} already uses its name",
                    SECTION,
                    SECTION,
                    provider.id());
        }
    }

    private static Optional<SsoProvider> keycloak(Provider settings) {
        String section = SECTION + ".client.keycloak";
        if (!isComplete(section, required(settings, settings.getIssuer()))) {
            return Optional.empty();
        }
        return issuer(section, settings.getIssuer())
                .map(
                        issuer ->
                                provider(
                                        "keycloak",
                                        "Keycloak",
                                        SsoProvider.Kind.DISCOVERED,
                                        issuer,
                                        settings,
                                        openIdScopes(settings.getScopes()),
                                        UsernameAttribute.PREFERRED_USERNAME));
    }

    private static Optional<SsoProvider> google(Provider settings) {
        if (!isComplete(SECTION + ".client.google", required(settings))) {
            return Optional.empty();
        }
        return Optional.of(
                provider(
                        "google",
                        "Google",
                        SsoProvider.Kind.GOOGLE,
                        GOOGLE_ISSUER,
                        settings,
                        openIdScopes(settings.getScopes()),
                        UsernameAttribute.EMAIL));
    }

    private static Optional<SsoProvider> gitHub(Provider settings) {
        if (!isComplete(SECTION + ".client.github", required(settings))) {
            return Optional.empty();
        }
        return Optional.of(
                provider(
                        "github",
                        "GitHub",
                        SsoProvider.Kind.GITHUB,
                        null,
                        settings,
                        scopes(settings.getScopes()),
                        UsernameAttribute.LOGIN));
    }

    private static Optional<SsoProvider> generic(OAUTH2 settings) {
        Map<String, String> required = new LinkedHashMap<>();
        required.put("issuer", settings.getIssuer());
        required.put("clientId", settings.getClientId());
        required.put("clientSecret", settings.getClientSecret());
        if (!isComplete(SECTION, required)) {
            return Optional.empty();
        }
        String id = id(settings.getProvider());
        return issuer(SECTION, settings.getIssuer())
                .map(
                        issuer ->
                                new SsoProvider(
                                        id,
                                        label(id, settings.getProvider()),
                                        SsoProvider.Kind.DISCOVERED,
                                        issuer,
                                        settings.getClientId().strip(),
                                        settings.getClientSecret().strip(),
                                        openIdScopes(settings.getScopes()),
                                        StringUtils.hasText(settings.getUseAsUsername())
                                                ? settings.getUseAsUsername().strip()
                                                : UsernameAttribute.EMAIL.getName()));
    }

    private static SsoProvider provider(
            String id,
            String label,
            SsoProvider.Kind kind,
            String issuer,
            Provider settings,
            Set<String> scopes,
            UsernameAttribute defaultUsername) {
        UsernameAttribute username =
                settings.getUseAsUsername() == null ? defaultUsername : settings.getUseAsUsername();
        return new SsoProvider(
                id,
                label,
                kind,
                issuer,
                settings.getClientId().strip(),
                settings.getClientSecret().strip(),
                scopes,
                username.getName());
    }

    private static Map<String, String> required(Provider settings) {
        Map<String, String> required = new LinkedHashMap<>();
        required.put("clientId", settings.getClientId());
        required.put("clientSecret", settings.getClientSecret());
        return required;
    }

    private static Map<String, String> required(Provider settings, String issuer) {
        Map<String, String> required = required(settings);
        required.put("issuer", issuer);
        return required;
    }

    /** Silent when every setting is blank: that provider is simply not in use. */
    private static boolean isComplete(String section, Map<String, String> required) {
        List<String> missing =
                required.entrySet().stream()
                        .filter(setting -> !StringUtils.hasText(setting.getValue()))
                        .map(Map.Entry::getKey)
                        .toList();
        if (!missing.isEmpty() && missing.size() < required.size()) {
            log.warn(
                    "Skipping the provider in {}: not set: {}",
                    section,
                    String.join(", ", missing));
        }
        return missing.isEmpty();
    }

    // The settings file describes this value both as the issuer and as the discovery address.
    private static Optional<String> issuer(String section, String configured) {
        String issuer = configured.strip();
        if (issuer.endsWith(DISCOVERY_PATH)) {
            issuer = issuer.substring(0, issuer.length() - DISCOVERY_PATH.length());
        }
        if (!PublicAddress.isWebAddress(issuer)) {
            log.warn("Skipping the provider in {}: issuer is not an http(s) address", section);
            return Optional.empty();
        }
        return Optional.of(issuer);
    }

    private static String id(String name) {
        String slug =
                name == null
                        ? ""
                        : name.toLowerCase(Locale.ROOT)
                                .replaceAll("[^a-z0-9]+", "-")
                                .replaceAll("^-|-$", "");
        return slug.isEmpty() ? "oidc" : slug;
    }

    private static String label(String id, String name) {
        return switch (id) {
            case "google" -> "Google";
            case "github" -> "GitHub";
            case "keycloak" -> "Keycloak";
            default ->
                    StringUtils.hasText(name)
                            ? StringUtils.capitalize(name.strip())
                            : "Single sign-on";
        };
    }

    private static Set<String> openIdScopes(Collection<String> configured) {
        Set<String> scopes = new LinkedHashSet<>();
        // Without it there is no ID token, and so no signed subject, issuer or nonce.
        scopes.add(OidcScopes.OPENID);
        scopes.addAll(scopes(configured));
        return scopes;
    }

    private static Set<String> scopes(Collection<String> configured) {
        Set<String> scopes = new LinkedHashSet<>();
        if (configured != null) {
            configured.stream()
                    .filter(StringUtils::hasText)
                    .map(String::strip)
                    .forEach(scopes::add);
        }
        return scopes;
    }
}
