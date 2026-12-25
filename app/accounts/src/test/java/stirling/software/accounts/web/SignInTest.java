package stirling.software.accounts.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MvcResult;

import jakarta.servlet.http.HttpServletRequest;

import stirling.software.accounts.AccountsIntegrationTest;
import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AccountRole;
import stirling.software.accounts.core.AccountService;

class SignInTest extends AccountsIntegrationTest {

    private static final String WRONG = "not the password";

    @MockitoSpyBean private PasswordEncoder passwordEncoder;

    private Account sam;

    @BeforeEach
    void createAccounts() {
        createAccount("admin", AccountRole.ADMIN);
        sam = createAccount("sam", AccountRole.MEMBER);
        events.all().clear();
    }

    @Test
    void signsInWithoutRegardToTheCaseOfTheName() throws Exception {
        attemptSignIn("SAM", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("sam"))
                .andExpect(jsonPath("$.lastSignInAt").isNotEmpty())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        AccountEvent event = events.last(AccountEvent.SIGN_IN);
        assertThat(event.actor()).isEqualTo("sam");
        assertThat(event.outcome()).isEqualTo(AccountEvent.Outcome.SUCCESS);
        assertThat(event.clientIp()).isEqualTo("127.0.0.1");
    }

    @Test
    void refusesEveryKindOfFailureIdenticallyAndAtTheCostOfOneHash() throws Exception {
        createAccount("disabled", AccountRole.MEMBER);
        disable("disabled");
        createAccount("locked", AccountRole.MEMBER);
        lock("locked");
        accountService.create(
                new AccountService.NewAccount("external", null, null, null, null, false));

        List<String> answers = new ArrayList<>();
        for (Map.Entry<String, String> attempt :
                List.of(
                        Map.entry("nobody", PASSWORD),
                        Map.entry("sam", WRONG),
                        Map.entry("disabled", PASSWORD),
                        Map.entry("locked", PASSWORD),
                        Map.entry("external", PASSWORD))) {
            clearInvocations(passwordEncoder);
            MvcResult result =
                    attemptSignIn(attempt.getKey(), attempt.getValue())
                            .andExpect(status().isUnauthorized())
                            .andReturn();
            verify(passwordEncoder, times(1)).matches(any(), any());
            answers.add(
                    result.getResponse().getContentAsString()
                            + result.getResponse().getHeaderNames());
            assertThat(result.getRequest().getSession(false)).isNull();
        }
        assertThat(answers.stream().distinct()).hasSize(1);
    }

    @Test
    void doesNotPublishANameThatMatchesNoAccount() throws Exception {
        attemptSignIn("a password typed here", PASSWORD).andExpect(status().isUnauthorized());

        AccountEvent event = events.last(AccountEvent.SIGN_IN);
        assertThat(event.actor()).isEqualTo(AccountEvent.ANONYMOUS);
        assertThat(event.outcome()).isEqualTo(AccountEvent.Outcome.FAILURE);
        assertThat(event.toString()).doesNotContain("typed here").doesNotContain(PASSWORD);
    }

    @Test
    void locksAfterTheConfiguredNumberOfFailures() throws Exception {
        for (int i = 0; i < 3; i++) {
            attemptSignIn("sam", WRONG).andExpect(status().isUnauthorized());
        }
        attemptSignIn("sam", PASSWORD).andExpect(status().isUnauthorized());
        assertThat(events.last(AccountEvent.SIGN_IN).details()).containsEntry("reason", "locked");

        Account locked = accounts.findById(sam.getId()).orElseThrow();
        assertThat(locked.getLockedUntil())
                .isBetween(
                        Instant.now().plus(Duration.ofMinutes(14)),
                        Instant.now().plus(Duration.ofMinutes(15)));

        locked.setLockedUntil(Instant.now().minusSeconds(1));
        accounts.save(locked);
        attemptSignIn("sam", PASSWORD).andExpect(status().isOk());
    }

    @Test
    void acceptsOnlyShortJsonFromStrangers() throws Exception {
        for (String path : List.of(SESSION, "/api/v1/accounts/setup")) {
            mvc.perform(withCsrf(post(path)).contentType("multipart/form-data; boundary=x"))
                    .andExpect(status().isUnsupportedMediaType())
                    .andExpect(jsonPath("$.code").value("json_required"));
            mvc.perform(
                            withCsrf(post(path))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(" ".repeat(SignInBodyFilter.MAX_BYTES + 1)))
                    .andExpect(status().isContentTooLarge());
        }
    }

    @Test
    void neverLooksForTheCsrfTokenInTheBody() throws Exception {
        MockHttpSession session = signIn("sam");
        HttpServletRequest[] seen = new HttpServletRequest[1];

        mvc.perform(
                        post(TOOL)
                                .session(session)
                                .contentType("multipart/form-data; boundary=x")
                                .with(
                                        request -> {
                                            seen[0] = spy(request);
                                            return (MockHttpServletRequest) seen[0];
                                        }))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("csrf_token_invalid"));

        verify(seen[0], never()).getParameter(any());
        verify(seen[0], never()).getParts();
    }

    @Test
    void forgetsFailuresAfterASuccess() throws Exception {
        for (int round = 0; round < 3; round++) {
            attemptSignIn("sam", WRONG).andExpect(status().isUnauthorized());
            attemptSignIn("sam", WRONG).andExpect(status().isUnauthorized());
            attemptSignIn("sam", PASSWORD).andExpect(status().isOk());
        }
    }

    @Test
    void countsParallelGuessesOneByOne() throws Exception {
        Callable<Integer> guess =
                () -> attemptSignIn("sam", WRONG).andReturn().getResponse().getStatus();
        try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
            for (Future<Integer> result : pool.invokeAll(Collections.nCopies(6, guess))) {
                assertThat(result.get()).isEqualTo(401);
            }
        }
        assertThat(accounts.findById(sam.getId()).orElseThrow().isLockedAt(Instant.now())).isTrue();
    }

    @Test
    void replacesTheSessionAtSignIn() throws Exception {
        MockHttpSession planted = new MockHttpSession();
        planted.setAttribute("planted", "value");

        MockHttpSession opened =
                sessionOf(
                        send(
                                        HttpMethod.POST,
                                        SESSION,
                                        planted,
                                        Map.of("username", "sam", "password", PASSWORD))
                                .andExpect(status().isOk()));

        assertThat(opened.getId()).isNotEqualTo(planted.getId());
        assertThat(opened.getAttribute("planted")).isNull();
        assertThat(planted.isInvalid()).isTrue();
        read(ME, opened).andExpect(status().isOk());
    }

    @Test
    void requiresTheCsrfTokenForBrowserChanges() throws Exception {
        MockHttpSession session = signIn("sam");

        mvc.perform(post(TOOL).session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("csrf_token_invalid"));
        mvc.perform(
                        post(SESSION)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"username\":\"sam\",\"password\":\"x\"}"))
                .andExpect(status().isForbidden());
        send(HttpMethod.POST, TOOL, session, null).andExpect(status().isOk());
    }

    @Test
    void handsOutAReadableCsrfCookie() throws Exception {
        MvcResult result = read("/api/v1/accounts/status", null).andReturn();

        assertThat(result.getResponse().getCookie("XSRF-TOKEN"))
                .isNotNull()
                .matches(cookie -> !cookie.isHttpOnly())
                .matches(cookie -> "Lax".equals(cookie.getAttribute("SameSite")));
    }

    @Test
    void endsTheSessionAtSignOut() throws Exception {
        MockHttpSession session = signIn("sam");

        send(HttpMethod.DELETE, SESSION, session, null).andExpect(status().isNoContent());

        assertThat(session.isInvalid()).isTrue();
        assertThat(events.last(AccountEvent.SIGN_OUT).actor()).isEqualTo("sam");
        send(HttpMethod.DELETE, SESSION, null, null).andExpect(status().isUnauthorized());
    }

    private void disable(String username) {
        accountService.update(idOf(username), new AccountService.Changes(null, null, null, false));
    }

    private void lock(String username) {
        Account account = accounts.findById(idOf(username)).orElseThrow();
        account.setLockedUntil(Instant.now().plusSeconds(600));
        accounts.save(account);
    }

    private UUID idOf(String username) {
        return accounts.findByUsernameKey(username).orElseThrow().getId();
    }
}
