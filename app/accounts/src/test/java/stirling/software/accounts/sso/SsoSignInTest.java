package stirling.software.accounts.sso;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import stirling.software.accounts.AccountsIntegrationTest;
import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AccountRole;
import stirling.software.accounts.core.AccountService;
import stirling.software.accounts.core.ExternalIdentityRepository;
import stirling.software.accounts.sso.StubProvider.Person;
import stirling.software.common.model.ApplicationProperties;

@ExtendWith(OutputCaptureExtension.class)
class SsoSignInTest extends AccountsIntegrationTest {

    private static final String GENERIC = "acme";
    private static final StubProvider STUB = StubProvider.start();
    private static final int LATE_PORT = freePort();
    private static final AdjustableClock CLOCK = new AdjustableClock();

    @TestBean private Clock accountsClock;
    @MockitoSpyBean private ProviderRegistrations registrations;
    @Autowired private ApplicationProperties properties;
    @Autowired private ExternalIdentityRepository identities;

    private ApplicationProperties.Security.OAUTH2 settings;

    static Clock accountsClock() {
        return CLOCK;
    }

    @DynamicPropertySource
    static void providers(DynamicPropertyRegistry registry) {
        registry.add("security.oauth2.enabled", () -> true);
        registry.add("security.oauth2.provider", () -> "Acme");
        registry.add("security.oauth2.issuer", () -> STUB.url(""));
        registry.add("security.oauth2.clientId", () -> StubProvider.CLIENT_ID);
        registry.add("security.oauth2.clientSecret", () -> StubProvider.CLIENT_SECRET);
        registry.add("security.oauth2.useAsUsername", () -> "preferred_username");
        registry.add("security.oauth2.scopes", () -> "openid, profile, email");
        String client = "security.oauth2.client.";
        registry.add(client + "keycloak.issuer", () -> "http://localhost:" + LATE_PORT);
        registry.add(client + "keycloak.clientId", () -> StubProvider.CLIENT_ID);
        registry.add(client + "keycloak.clientSecret", () -> StubProvider.CLIENT_SECRET);
        registry.add(client + "github.clientId", () -> StubProvider.CLIENT_ID);
        registry.add(client + "github.clientSecret", () -> StubProvider.CLIENT_SECRET);
        registry.add(client + "google.clientId", () -> "incomplete");
    }

    @BeforeEach
    void setUp() {
        createAccount("admin", AccountRole.ADMIN);
        events.all().clear();
        settings = properties.getSecurity().getOauth2();
        settings.setAutoCreateUser(true);
        settings.setBlockRegistration(false);
        settings.setDebugLogging(false);
        settings.setAllowedEmailDomains(List.of());
    }

    @AfterAll
    static void stopProvider() {
        STUB.close();
    }

    @Test
    void createsAnAccountAtTheFirstSignIn(CapturedOutput output) throws Exception {
        ResultActions result =
                signInThrough(
                        GENERIC,
                        Person.of(
                                "sub", "u-1",
                                "preferred_username", "sam",
                                "name", "Sam Doe",
                                "email", "sam@example.com"));

        result.andExpect(status().isFound()).andExpect(header().string("Location", "/"));
        MockHttpSession session = sessionOf(result);
        read(ME, session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("sam"))
                .andExpect(jsonPath("$.displayName").value("Sam Doe"))
                .andExpect(jsonPath("$.email").value("sam@example.com"))
                .andExpect(jsonPath("$.role").value("MEMBER"))
                .andExpect(jsonPath("$.hasPassword").value(false));

        AccountEvent event = events.last(AccountEvent.SIGN_IN);
        assertThat(event.outcome()).isEqualTo(AccountEvent.Outcome.SUCCESS);
        assertThat(event.actor()).isEqualTo("sam");
        assertThat(event.details()).containsEntry("method", GENERIC);
        assertThat(event.clientIp()).isEqualTo("127.0.0.1");

        assertThat(Collections.list(session.getAttributeNames()))
                .containsExactly("SPRING_SECURITY_CONTEXT");
        assertThat(STUB.issuedTokens()).isNotEmpty();
        assertThat(output.getAll())
                .doesNotContain(STUB.issuedTokens())
                .doesNotContain("sam@example.com");
    }

    @Test
    void findsTheSameAccountAgainWhateverTheProviderNowCallsIt() throws Exception {
        signInThrough(GENERIC, Person.of("sub", "u-1", "preferred_username", "sam"));

        ResultActions again =
                signInThrough(GENERIC, Person.of("sub", "u-1", "preferred_username", "renamed"));

        read(ME, sessionOf(again)).andExpect(jsonPath("$.username").value("sam"));
        assertThat(accounts.count()).isEqualTo(2);
    }

    @Test
    void asksForACodeWithStateNonceAndPkce() throws Exception {
        String location = start(GENERIC, null).andReturn().getResponse().getRedirectedUrl();

        assertThat(location).startsWith(STUB.url("/authorize"));
        assertThat(StubProvider.query(URI.create(location).getRawQuery()))
                .containsEntry("response_type", "code")
                .containsEntry("client_id", StubProvider.CLIENT_ID)
                .containsEntry("scope", "openid profile email")
                .containsEntry("redirect_uri", "http://localhost/login/oauth2/code/acme")
                .containsEntry("code_challenge_method", "S256")
                .containsKeys("state", "nonce", "code_challenge");
    }

    @Test
    void refusesAnAnswerThatThisSessionDidNotAskFor() throws Exception {
        Person sam = Person.of("sub", "u-1", "preferred_username", "sam");
        ResultActions started = start(GENERIC, null);
        URI callback = STUB.authorize(locationOf(started), sam);

        refused(
                callback(callback.toString().replaceAll("state=[^&]+", "state=other"), started),
                SsoError.SIGN_IN_EXPIRED);
        refused(mvc.perform(get(callback)), SsoError.SIGN_IN_EXPIRED);
        assertThat(accounts.count()).isEqualTo(1);
    }

    @Test
    void refusesAnswersThatAreReplayed() throws Exception {
        ResultActions started = start(GENERIC, null);
        URI callback =
                STUB.authorize(
                        locationOf(started), Person.of("sub", "u-1", "preferred_username", "sam"));
        callback(callback.toString(), started).andExpect(header().string("Location", "/"));

        refused(mvc.perform(get(callback)), SsoError.SIGN_IN_EXPIRED);
    }

    @ParameterizedTest
    @CsvSource({
        "nonce, someone-elses, invalid_nonce",
        "nonce, , invalid_nonce",
        "aud, another-app, invalid_id_token",
        "iss, https://evil.example, invalid_id_token",
        "sub, , invalid_id_token",
    })
    void refusesAnIdTokenMeantForSomethingElse(String claim, String value, String error)
            throws Exception {
        Person person = Person.of("sub", "u-1", "preferred_username", "sam", claim, value);

        refused(signInThrough(GENERIC, person), SsoError.SIGN_IN_FAILED);

        assertThat(events.last(AccountEvent.SIGN_IN).details()).containsEntry("error", error);
        assertThat(accounts.count()).isEqualTo(1);
    }

    @Test
    void refusesAnExpiredIdToken() throws Exception {
        long anHourAgo = Instant.now().minusSeconds(3600).getEpochSecond();
        Person person = Person.of("sub", "u-1", "iat", anHourAgo - 60, "exp", anHourAgo);

        refused(signInThrough(GENERIC, person), SsoError.SIGN_IN_FAILED);
    }

    @Test
    void refusesAnIdTokenSignedWithAnotherKey(CapturedOutput output) throws Exception {
        Person person = Person.of("sub", "u-1", "preferred_username", "sam").signedByAnotherKey();

        refused(signInThrough(GENERIC, person), SsoError.SIGN_IN_FAILED);

        assertThat(accounts.count()).isEqualTo(1);
        assertThat(output.getAll()).doesNotContain(STUB.issuedTokens());
    }

    @Test
    void neverLinksToAnAccountWithTheSameUsername() throws Exception {
        createAccount("sam", AccountRole.ADMIN);

        refused(
                signInThrough(GENERIC, Person.of("sub", "u-1", "preferred_username", "SAM")),
                SsoError.USERNAME_TAKEN);

        assertThat(identities.count()).isZero();
        assertThat(events.last(AccountEvent.SIGN_IN).actor()).isEqualTo(AccountEvent.ANONYMOUS);
        assertThat(events.last(AccountEvent.SIGN_IN).details())
                .containsEntry("reason", "username_taken")
                .containsEntry("subject", "u-1")
                .containsEntry("username", "SAM");
    }

    @Test
    void neverLinksToAnAccountWithTheSameEmail() throws Exception {
        Account local = createAccount("sam", AccountRole.ADMIN);
        accountService.updateProfile(local.getId(), null, "sam@example.com");

        ResultActions result =
                signInThrough(
                        GENERIC,
                        Person.of(
                                "sub", "u-1",
                                "preferred_username", "samuel",
                                "email", "sam@example.com"));

        read(ME, sessionOf(result))
                .andExpect(jsonPath("$.username").value("samuel"))
                .andExpect(jsonPath("$.role").value("MEMBER"));
        assertThat(accountService.identitiesOf(local.getId())).isEmpty();
    }

    @Test
    void refusesADisabledAccount() throws Exception {
        signInThrough(GENERIC, Person.of("sub", "u-1", "preferred_username", "sam"));
        accountService.update(
                accounts.findByUsernameKey("sam").orElseThrow().getId(),
                new AccountService.Changes(null, null, null, false));

        refused(
                signInThrough(GENERIC, Person.of("sub", "u-1", "preferred_username", "sam")),
                SsoError.ACCOUNT_DISABLED);

        assertThat(events.last(AccountEvent.SIGN_IN).actor()).isEqualTo("sam");
    }

    @Test
    void createsNobodyWhileRegistrationIsBlockedButLetsLinkedPeopleIn() throws Exception {
        Person sam = Person.of("sub", "u-1", "preferred_username", "sam");
        settings.setBlockRegistration(true);
        refused(signInThrough(GENERIC, sam), SsoError.REGISTRATION_BLOCKED);
        settings.setBlockRegistration(false);
        settings.setAutoCreateUser(false);
        refused(signInThrough(GENERIC, sam), SsoError.REGISTRATION_BLOCKED);

        Account local = createAccount("local", AccountRole.MEMBER);
        send(
                        HttpMethod.POST,
                        identitiesPath(local),
                        signIn("admin"),
                        Map.of("provider", GENERIC, "subject", "u-1"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.provider").value(GENERIC))
                .andExpect(jsonPath("$.label").value("Acme"))
                .andExpect(jsonPath("$.subject").value("u-1"));

        read(ME, sessionOf(signInThrough(GENERIC, sam)))
                .andExpect(jsonPath("$.username").value("local"));
    }

    @Test
    void waitsForSetupBeforeCreatingAnyone() throws Exception {
        accounts.deleteAll();

        refused(
                signInThrough(GENERIC, Person.of("sub", "u-1", "preferred_username", "sam")),
                SsoError.SETUP_REQUIRED);
        assertThat(accounts.count()).isZero();
    }

    @Test
    void explainsAUsernameItCannotUse() throws Exception {
        refused(signInThrough(GENERIC, Person.of("sub", "u-1")), SsoError.USERNAME_MISSING);
        refused(
                signInThrough(GENERIC, Person.of("sub", "u-1", "preferred_username", "a/b")),
                SsoError.USERNAME_INVALID);
        refused(
                signInThrough(GENERIC, Person.of("sub", "u-1", "preferred_username", "system")),
                SsoError.USERNAME_RESERVED);
    }

    @Test
    void ignoresAnEmailTheProviderHasNotVerified() throws Exception {
        ResultActions result =
                signInThrough(
                        GENERIC,
                        Person.of(
                                "sub", "u-1",
                                "preferred_username", "Sam Doe",
                                "email", "boss@example.com",
                                "email_verified", false));

        read(ME, sessionOf(result))
                .andExpect(jsonPath("$.username").value("Sam.Doe"))
                .andExpect(jsonPath("$.email").isEmpty());
    }

    @Test
    void keepsTheCurrentSessionWhenAnotherSignInIsRefused() throws Exception {
        MockHttpSession admin = signIn("admin");
        ResultActions started = start(GENERIC, admin);
        URI callback =
                STUB.authorize(
                        locationOf(started),
                        Person.of("sub", "u-1", "preferred_username", "admin"));

        refused(callback(callback.toString(), started), SsoError.USERNAME_TAKEN);

        read(ME, admin).andExpect(jsonPath("$.username").value("admin"));
    }

    @Test
    void reportsThatThePersonCancelled() throws Exception {
        ResultActions started = start(GENERIC, null);
        String state = StubProvider.query(locationOf(started)).get("state");

        refused(
                mvc.perform(
                        get("/login/oauth2/code/acme")
                                .session(sessionOf(started))
                                .queryParam("error", "access_denied")
                                .queryParam("error_description", "<b>text</b>")
                                .queryParam("state", state)),
                SsoError.ACCESS_DENIED);
    }

    @Test
    void doesNotRepeatAnErrorCodeMadeUpByTheCaller() throws Exception {
        ResultActions started = start(GENERIC, null);
        String state = StubProvider.query(locationOf(started)).get("state");

        refused(
                mvc.perform(
                        get("/login/oauth2/code/acme")
                                .session(sessionOf(started))
                                .queryParam("error", "<b>made up</b>\r\nX: y")
                                .queryParam("state", state)),
                SsoError.SIGN_IN_FAILED);
        assertThat(events.last(AccountEvent.SIGN_IN).details()).containsEntry("error", "other");
    }

    @Test
    void doesNotKnowOtherProviders() throws Exception {
        refused(mvc.perform(get("/oauth2/authorization/nobody")), SsoError.PROVIDER_UNKNOWN);
        assertThat(events.last(AccountEvent.SIGN_IN).details()).containsEntry("method", "sso");
    }

    @Test
    void startsWithoutAProviderThatIsDownAndUsesItOnceItIsUp() throws Exception {
        refused(start("keycloak", null), SsoError.PROVIDER_UNAVAILABLE);

        try (StubProvider late = StubProvider.start(LATE_PORT)) {
            refused(start("keycloak", null), SsoError.PROVIDER_UNAVAILABLE);
            CLOCK.advance(ProviderRegistrations.RETRY_AFTER);

            ResultActions started = start("keycloak", null);
            Person person = Person.of("sub", "k-1", "preferred_username", "kim");
            URI callback = late.authorize(locationOf(started), person);
            ResultActions result = callback(callback.toString(), started);

            read(ME, sessionOf(result)).andExpect(jsonPath("$.username").value("kim"));
        }
    }

    @Test
    void identifiesGitHubPeopleByNumber() throws Exception {
        ClientRegistration real = registrations.get("github");
        doReturn(
                        ClientRegistration.withClientRegistration(real)
                                .authorizationUri(STUB.url("/authorize"))
                                .tokenUri(STUB.url("/token"))
                                .userInfoUri(STUB.url("/userinfo"))
                                .build())
                .when(registrations)
                .get("github");

        refused(
                signInThrough("github", Person.of("id", 583231, "login", "octo")),
                SsoError.REGISTRATION_BLOCKED);
        settings.setAllowedEmailDomains(List.of("*"));
        signInThrough("github", Person.of("id", 583231, "login", "octo"));
        ResultActions renamed =
                signInThrough("github", Person.of("id", 583231, "login", "octo-renamed"));
        read(ME, sessionOf(renamed)).andExpect(jsonPath("$.username").value("octo"));

        refused(
                signInThrough("github", Person.of("id", 99, "login", "octo")),
                SsoError.USERNAME_TAKEN);
    }

    @Test
    void letsOnlyVerifiedPeopleOfTheAllowedDomainsJoin() throws Exception {
        settings.setAllowedEmailDomains(List.of("example.com"));

        for (Object[] verified : new Object[][] {{}, {"email_verified", false}}) {
            refused(
                    signInThrough(GENERIC, person("eve", "eve@example.com", verified)),
                    SsoError.REGISTRATION_BLOCKED);
        }
        for (String email : List.of("eve@evil.example", "eve@example.com.evil", "example.com@x")) {
            refused(
                    signInThrough(GENERIC, person("eve", email, "email_verified", true)),
                    SsoError.REGISTRATION_BLOCKED);
        }

        settings.setAllowedEmailDomains(List.of("example.com", "", " "));
        for (Person stranger :
                List.of(
                        Person.of("sub", "eve", "preferred_username", "eve"),
                        person("eve", "eve@evil.example"),
                        person("eve", "eve@", "email_verified", true))) {
            refused(signInThrough(GENERIC, stranger), SsoError.REGISTRATION_BLOCKED);
        }

        ResultActions result =
                signInThrough(GENERIC, person("sam", "sam@EXAMPLE.com", "email_verified", true));
        read(ME, sessionOf(result)).andExpect(jsonPath("$.username").value("sam"));
    }

    private static Person person(String name, String email, Object... more) {
        List<Object> claims =
                new ArrayList<>(List.of("sub", name, "preferred_username", name, "email", email));
        claims.addAll(List.of(more));
        return Person.of(claims.toArray());
    }

    @Test
    void keepsTheSubjectsOfDifferentProvidersApart() throws Exception {
        Account local = createAccount("local", AccountRole.MEMBER);
        accountService.linkIdentity(local.getId(), "https://other.example", "u-1");

        ResultActions result =
                signInThrough(GENERIC, Person.of("sub", "u-1", "preferred_username", "sam"));

        read(ME, sessionOf(result)).andExpect(jsonPath("$.username").value("sam"));
    }

    @Test
    void offersEveryUsableProvider() throws Exception {
        read("/api/v1/accounts/status", null)
                .andExpect(
                        jsonPath("$.providers[*].id")
                                .value(containsInAnyOrder("acme", "keycloak", "github")))
                .andExpect(
                        jsonPath("$.providers[*].label")
                                .value(containsInAnyOrder("Acme", "Keycloak", "GitHub")));
    }

    @Test
    void letsAdministratorsManageIdentities() throws Exception {
        Account sam = createAccount("sam", AccountRole.MEMBER);
        MockHttpSession admin = signIn("admin");
        String path = identitiesPath(sam);

        send(HttpMethod.POST, path, admin, Map.of("provider", "github", "subject", "octo"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("subject_invalid"));
        send(HttpMethod.POST, path, admin, Map.of("provider", "nobody", "subject", "1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("provider_unknown"));
        send(HttpMethod.POST, path, admin, Map.of("provider", "github", "subject", "42"))
                .andExpect(status().isCreated());
        send(HttpMethod.POST, path, admin, Map.of("provider", "github", "subject", "42"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("identity_taken"));
        accountService.linkIdentity(sam.getId(), "https://retired.example", "s");

        String id =
                bodyOf(
                                read(path, admin)
                                        .andExpect(jsonPath("$.length()").value(2))
                                        .andExpect(jsonPath("$[0].provider").value("github"))
                                        .andExpect(
                                                jsonPath("$[1].provider")
                                                        .value("https://retired.example")))
                        .get(0)
                        .get("id")
                        .asString();
        send(HttpMethod.DELETE, path + "/" + id, admin, null).andExpect(status().isNoContent());
        read(path, admin).andExpect(jsonPath("$.length()").value(1));
        read(path.replace(sam.getId().toString(), "00000000-0000-0000-0000-000000000000"), admin)
                .andExpect(status().isNotFound());
    }

    @Test
    void hidesIdentitiesFromMembers() throws Exception {
        Account sam = createAccount("sam", AccountRole.MEMBER);
        MockHttpSession session = signIn("sam");
        String path = identitiesPath(sam);

        read(path, session).andExpect(status().isForbidden());
        send(HttpMethod.POST, path, session, Map.of("provider", "github", "subject", "42"))
                .andExpect(status().isForbidden());
        send(HttpMethod.DELETE, path + "/" + sam.getId(), session, null)
                .andExpect(status().isForbidden());
        read(path, null).andExpect(status().isUnauthorized());
    }

    @Test
    void logsClaimValuesOnlyWhenAskedTo(CapturedOutput output) throws Exception {
        signInThrough(GENERIC, Person.of("sub", "u-1", "secretly", "quiet-value"));
        assertThat(output.getAll()).contains("secretly").doesNotContain("quiet-value");

        settings.setDebugLogging(true);
        signInThrough(GENERIC, Person.of("sub", "u-1", "secretly", "loud-value"));
        assertThat(output.getAll()).contains("loud-value").doesNotContain(STUB.issuedTokens());
    }

    private ResultActions signInThrough(String provider, Person person) throws Exception {
        ResultActions started = start(provider, null);
        return callback(STUB.authorize(locationOf(started), person).toString(), started);
    }

    private ResultActions start(String provider, MockHttpSession session) throws Exception {
        MockHttpServletRequestBuilder request = get("/oauth2/authorization/" + provider);
        return mvc.perform(session == null ? request : request.session(session))
                .andExpect(status().isFound());
    }

    private ResultActions callback(String url, ResultActions started) throws Exception {
        return mvc.perform(get(URI.create(url)).session(sessionOf(started)));
    }

    private static String locationOf(ResultActions result) {
        return result.andReturn().getResponse().getHeader("Location");
    }

    private void refused(ResultActions result, SsoError error) throws Exception {
        result.andExpect(status().isFound())
                .andExpect(header().string("Location", "/login?error=" + error.code()));
        AccountEvent event = events.last(AccountEvent.SIGN_IN);
        assertThat(event.outcome()).isEqualTo(AccountEvent.Outcome.FAILURE);
        assertThat(event.details()).containsEntry("reason", error.code());
    }

    private static String identitiesPath(Account account) {
        return USERS + "/" + account.getId() + "/identities";
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class AdjustableClock extends Clock {

        private volatile Duration ahead = Duration.ZERO;

        void advance(Duration duration) {
            ahead = ahead.plus(duration);
        }

        @Override
        public Instant instant() {
            return Instant.now().plus(ahead);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
