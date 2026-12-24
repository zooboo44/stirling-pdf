package stirling.software.accounts.sso;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import stirling.software.accounts.AccountsTestApplication;
import stirling.software.accounts.core.AccountRepository;
import stirling.software.accounts.core.AccountRole;
import stirling.software.accounts.core.AccountService;
import stirling.software.accounts.core.ExternalIdentityRepository;
import stirling.software.accounts.sso.StubProvider.Person;

/** The whole exchange over HTTP, with real cookies, under a context path. */
@SpringBootTest(
        classes = AccountsTestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "server.servlet.context-path=/pdf",
            "security.enableLogin=true",
            "spring.datasource.url=jdbc:h2:mem:sso-server;DB_CLOSE_DELAY=-1",
            "spring.jpa.hibernate.ddl-auto=update",
            "spring.jpa.open-in-view=false",
            "security.oauth2.enabled=true",
            "security.oauth2.provider=acme",
            "security.oauth2.useAsUsername=email"
        })
@Import(SsoServerTest.WebApp.class)
class SsoServerTest {

    private static final StubProvider STUB = StubProvider.start();

    @LocalServerPort private int port;
    @Autowired private AccountService accountService;
    @Autowired private AccountRepository accounts;
    @Autowired private ExternalIdentityRepository identities;

    private final HttpClient browser =
            HttpClient.newBuilder().cookieHandler(new CookieManager()).build();

    @DynamicPropertySource
    static void provider(DynamicPropertyRegistry registry) {
        registry.add("security.oauth2.issuer", () -> STUB.url(""));
        registry.add("security.oauth2.clientId", () -> StubProvider.CLIENT_ID);
        registry.add("security.oauth2.clientSecret", () -> StubProvider.CLIENT_SECRET);
    }

    @TestConfiguration
    @RestController
    static class WebApp {

        @GetMapping("/login")
        String signInScreen() {
            return "the web app";
        }
    }

    @BeforeEach
    void createAdmin() {
        identities.deleteAll();
        accounts.deleteAll();
        accountService.create(
                new AccountService.NewAccount("admin", null, null, null, AccountRole.ADMIN, false));
    }

    @AfterAll
    static void stopProvider() {
        STUB.close();
    }

    @Test
    void signsInAndReturnsToTheApp() throws Exception {
        STUB.visitor(Person.of("sub", "u-1", "email", "sam@example.com", "email_verified", true));

        assertThat(signIn()).isEqualTo("/pdf/");

        HttpResponse<String> me = open("/pdf/api/v1/accounts/me");
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(me.body()).contains("\"username\":\"sam@example.com\"");
    }

    @Test
    void returnsToTheSignInScreenAfterARefusal() throws Exception {
        STUB.visitor(Person.of("sub", "u-1", "email", "sam@example.com", "email_verified", false));

        String location = signIn();

        assertThat(location).isEqualTo("/pdf/login?error=email_unverified");
        HttpResponse<String> screen = open(location);
        assertThat(screen.statusCode()).isEqualTo(200);
        assertThat(screen.body()).isEqualTo("the web app");
        assertThat(open("/pdf/api/v1/accounts/me").statusCode()).isEqualTo(401);
    }

    // With a single provider Spring Security would by default send browsers straight to it.
    @Test
    void asksForSignInWithoutRedirecting() throws Exception {
        HttpResponse<String> response =
                browser.send(
                        HttpRequest.newBuilder(uri("/pdf/api/v1/accounts/me"))
                                .header("Accept", "text/html")
                                .build(),
                        HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).contains("sign_in_required");
    }

    /** Follows the redirects a browser would and returns the last one, back into the app. */
    private String signIn() throws Exception {
        HttpResponse<String> started = open("/pdf/oauth2/authorization/acme");
        assertThat(started.statusCode()).isEqualTo(302);
        HttpResponse<String> provider = open(location(started));
        assertThat(location(provider)).startsWith(uri("/pdf/login/oauth2/code/acme").toString());
        HttpResponse<String> finished = open(location(provider));
        assertThat(finished.statusCode()).isEqualTo(302);
        return location(finished);
    }

    private HttpResponse<String> open(String address) throws Exception {
        return browser.send(
                HttpRequest.newBuilder(uri("/").resolve(address)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private static String location(HttpResponse<?> response) {
        return response.headers().firstValue("Location").orElseThrow();
    }
}
