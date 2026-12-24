package stirling.software.accounts.sso;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.client.registration.ClientRegistration;

import stirling.software.common.model.ApplicationProperties;
import stirling.software.common.model.ApplicationProperties.Security.OAUTH2;
import stirling.software.common.model.enumeration.UsernameAttribute;
import stirling.software.common.model.oauth2.Provider;

@ExtendWith(OutputCaptureExtension.class)
class SsoProvidersTest {

    private final ApplicationProperties properties = new ApplicationProperties();
    private final OAUTH2 settings = properties.getSecurity().getOauth2();

    @BeforeEach
    void enable() {
        settings.setEnabled(true);
    }

    @Test
    void readsEveryProvider() {
        generic("https://id.example.com", "Acme Corp");
        complete(settings.getClient().getGoogle());
        complete(settings.getClient().getGithub());
        complete(settings.getClient().getKeycloak());
        settings.getClient().getKeycloak().setIssuer("https://kc.example.com/realms/main");

        SsoProviders providers = new SsoProviders(properties);

        assertThat(providers.providers())
                .extracting("id")
                .containsExactly("keycloak", "google", "github", "acme-corp");
        assertThat(providers.find("acme-corp").orElseThrow().label()).isEqualTo("Acme Corp");
        assertThat(providers.find("keycloak").orElseThrow().usernameClaim())
                .isEqualTo("preferred_username");
        assertThat(providers.find("github").orElseThrow().usernameClaim()).isEqualTo("login");
    }

    @ParameterizedTest
    @ValueSource(strings = {"normal", "saml2"})
    void offersNothingWhenTheLoginMethodRulesItOut(String method) {
        generic("https://id.example.com", "acme");
        properties.getSecurity().setLoginMethod(method);

        assertThat(new SsoProviders(properties).isEmpty()).isTrue();
    }

    @Test
    void offersNothingWhileDisabled(CapturedOutput output) {
        generic("https://id.example.com", "acme");
        settings.setEnabled(false);

        assertThat(new SsoProviders(properties).isEmpty()).isTrue();
        assertThat(output.getAll()).doesNotContain("oauth2");
    }

    @Test
    void namesWhatAnIncompleteProviderLacks(CapturedOutput output) {
        settings.getClient().getKeycloak().setClientId("app");
        generic("https://id.example.com", "acme");

        assertThat(new SsoProviders(properties).providers()).hasSize(1);
        assertThat(output.getAll().lines().filter(line -> line.contains("Skipping")))
                .singleElement()
                .asString()
                .contains("security.oauth2.client.keycloak")
                .contains("clientSecret, issuer");
    }

    @Test
    void keepsTheNamedProviderWhenTheGenericOneUsesItsName(CapturedOutput output) {
        complete(settings.getClient().getGoogle());
        generic("https://id.example.com", "google");

        SsoProviders providers = new SsoProviders(properties);

        assertThat(providers.find("google").orElseThrow().kind())
                .isEqualTo(SsoProvider.Kind.GOOGLE);
        assertThat(output.getAll()).contains("already uses its name");
    }

    @ParameterizedTest
    @ValueSource(strings = {"id.example.com", "ftp://id.example.com", "https://", "not a url"})
    void skipsAnIssuerThatIsNoWebAddress(String issuer) {
        generic(issuer, "acme");

        assertThat(new SsoProviders(properties).isEmpty()).isTrue();
    }

    @Test
    void acceptsTheDiscoveryAddressAsIssuer() {
        generic("https://id.example.com/.well-known/openid-configuration", "");

        assertThat(new SsoProviders(properties).find("oidc").orElseThrow().issuer())
                .isEqualTo("https://id.example.com");
    }

    @Test
    void filesIdentitiesUnderTheIssuer() {
        String issuer = "https://id.example.com/" + "x".repeat(100);
        generic(issuer, "acme");
        String longKey = new SsoProviders(properties).find("acme").orElseThrow().identityKey();
        assertThat(longKey).startsWith("sha256:").hasSizeLessThanOrEqualTo(100);

        generic(issuer + "y", "acme");
        assertThat(new SsoProviders(properties).find("acme").orElseThrow().identityKey())
                .isNotEqualTo(longKey);
        generic("https://id.example.com", "acme");
        assertThat(new SsoProviders(properties).find("acme").orElseThrow().identityKey())
                .isEqualTo("https://id.example.com");
    }

    @Test
    void buildsGoogleWithoutContactingIt() {
        complete(settings.getClient().getGoogle());
        settings.getClient().getGoogle().setScopes("email, profile");
        settings.getClient().getGoogle().setUseAsUsername(UsernameAttribute.NAME);

        ClientRegistration google = registration("google");

        assertThat(google.getScopes()).containsExactly("openid", "email", "profile");
        assertThat(google.getProviderDetails().getIssuerUri())
                .isEqualTo("https://accounts.google.com");
        assertThat(google.getClientSettings().isRequireProofKey()).isTrue();
        assertThat(google.getRedirectUri())
                .isEqualTo("{baseUrl}/login/oauth2/code/{registrationId}");
    }

    // Auth0 issuers end in a slash, and the issuer in the metadata must match it exactly.
    @Test
    void discoversAnIssuerThatEndsInASlash() {
        try (StubProvider stub = StubProvider.start()) {
            generic(stub.url("/slash/"), "acme");

            assertThat(registration("acme").getProviderDetails().getTokenUri())
                    .isEqualTo(stub.url("/token"));
        }
    }

    @ParameterizedTest
    @CsvSource({
        "'', /pdf, /pdf/, {baseUrl}",
        "'', '', /, {baseUrl}",
        "https://pdf.example.com/, '', /, https://pdf.example.com",
        "https://example.com/tools/pdf, '', /tools/pdf/, https://example.com/tools/pdf",
        "https://example.com//evil.example, '', /evil.example/, https://example.com//evil.example",
        "javascript:alert(1), '', /, {baseUrl}",
    })
    void usesThePublicAddressForRedirects(
            String redirectBaseUrl, String contextPath, String root, String callbackBase) {
        settings.setRedirectBaseUrl(redirectBaseUrl);
        PublicAddress address = new PublicAddress(properties);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContextPath(contextPath);
        MockHttpServletResponse success = new MockHttpServletResponse();
        MockHttpServletResponse failure = new MockHttpServletResponse();

        address.redirectToApp(request, success);
        address.redirectToSignIn(request, failure, SsoError.ACCOUNT_DISABLED);

        assertThat(success.getHeader("Location")).isEqualTo(root);
        assertThat(failure.getHeader("Location")).isEqualTo(root + "login?error=account_disabled");
        assertThat(address.callbackTemplate())
                .isEqualTo(callbackBase + "/login/oauth2/code/{registrationId}");
    }

    private ClientRegistration registration(String id) {
        return new ProviderRegistrations(
                        new SsoProviders(properties),
                        new PublicAddress(properties),
                        Clock.systemUTC())
                .get(id);
    }

    private void generic(String issuer, String name) {
        settings.setIssuer(issuer);
        settings.setProvider(name);
        settings.setClientId("app");
        settings.setClientSecret("secret");
    }

    private static void complete(Provider provider) {
        provider.setClientId("app");
        provider.setClientSecret("secret");
    }
}
