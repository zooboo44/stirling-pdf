package stirling.software.accounts;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import jakarta.servlet.http.Cookie;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AccountRepository;
import stirling.software.accounts.core.AccountRole;
import stirling.software.accounts.core.AccountService;
import stirling.software.accounts.core.ApiKeyRepository;
import stirling.software.accounts.core.ExternalIdentityRepository;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Runs the whole module on an in-memory database that every test starts with empty. */
@SpringBootTest(
        classes = AccountsTestApplication.class,
        properties = {
            "security.enableLogin=true",
            "security.loginAttemptCount=3",
            "security.loginResetTimeMinutes=15",
            "spring.datasource.url=jdbc:h2:mem:accounts;DB_CLOSE_DELAY=-1",
            "spring.jpa.hibernate.ddl-auto=update",
            "spring.jpa.open-in-view=false"
        })
@AutoConfigureMockMvc
@Import(AccountsIntegrationTest.EventLog.class)
public abstract class AccountsIntegrationTest {

    protected static final String PASSWORD = "correct horse battery";
    protected static final String ME = "/api/v1/accounts/me";
    protected static final String SESSION = "/api/v1/accounts/session";
    protected static final String USERS = "/api/v1/accounts/users";
    protected static final String KEYS = "/api/v1/accounts/me/keys";
    protected static final String TOOL = "/api/v1/misc/whoami";

    private static final String CSRF_TOKEN = UUID.randomUUID().toString();

    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper json;
    @Autowired protected AccountService accountService;
    @Autowired protected AccountRepository accounts;
    @Autowired protected EventLog events;
    @Autowired private ApiKeyRepository apiKeys;
    @Autowired private ExternalIdentityRepository identities;

    @TestConfiguration
    public static class EventLog {

        private final List<AccountEvent> published = new CopyOnWriteArrayList<>();

        @EventListener
        void on(AccountEvent event) {
            published.add(event);
        }

        public List<AccountEvent> all() {
            return published;
        }

        public AccountEvent last(String action) {
            return published.stream()
                    .filter(event -> event.action().equals(action))
                    .reduce((first, second) -> second)
                    .orElseThrow(() -> new AssertionError("No event " + action));
        }
    }

    @BeforeEach
    void emptyDatabase() {
        apiKeys.deleteAll();
        identities.deleteAll();
        accounts.deleteAll();
        events.all().clear();
    }

    protected Account createAccount(String username, AccountRole role) {
        return accountService.create(
                new AccountService.NewAccount(username, PASSWORD, null, null, role, false));
    }

    protected ResultActions attemptSignIn(String username, String password) throws Exception {
        return send(
                HttpMethod.POST, SESSION, null, Map.of("username", username, "password", password));
    }

    protected MockHttpSession signIn(String username, String password) throws Exception {
        return sessionOf(attemptSignIn(username, password).andExpect(status().isOk()));
    }

    protected MockHttpSession signIn(String username) throws Exception {
        return signIn(username, PASSWORD);
    }

    protected static MockHttpSession sessionOf(ResultActions result) {
        return (MockHttpSession) result.andReturn().getRequest().getSession(false);
    }

    /** Sends a browser request with a valid CSRF token; session and body may be null. */
    protected ResultActions send(
            HttpMethod method, String path, MockHttpSession session, Object body) throws Exception {
        MockHttpServletRequestBuilder request = request(method, path);
        if (session != null) {
            request.session(session);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(withCsrf(request));
    }

    protected ResultActions read(String path, MockHttpSession session) throws Exception {
        MockHttpServletRequestBuilder request = get(path);
        return mvc.perform(session == null ? request : request.session(session));
    }

    protected static MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request) {
        return request.cookie(new Cookie("XSRF-TOKEN", CSRF_TOKEN))
                .header("X-XSRF-TOKEN", CSRF_TOKEN);
    }

    protected ResultActions callTool(String apiKey) throws Exception {
        return mvc.perform(post(TOOL).header("X-API-KEY", apiKey));
    }

    protected String createKey(MockHttpSession session) throws Exception {
        return bodyOf(
                        send(HttpMethod.POST, KEYS, session, Map.of("label", "test"))
                                .andExpect(status().isCreated()))
                .get("key")
                .asString();
    }

    protected JsonNode bodyOf(ResultActions result) throws Exception {
        MvcResult mvcResult = result.andReturn();
        return json.readTree(mvcResult.getResponse().getContentAsString());
    }
}
