package stirling.software.accounts.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import jakarta.servlet.http.HttpServletResponse;

import stirling.software.accounts.AccountsIntegrationTest;
import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AccountRole;
import stirling.software.accounts.core.AccountService;

@Import(AccessRulesTest.Extensions.class)
class AccessRulesTest extends AccountsIntegrationTest {

    private Account admin;
    private Account sam;

    @TestConfiguration
    static class Extensions {

        @Bean
        SignInProviderSource provider() {
            return () -> List.of(new SignInProvider("acme", "Acme"));
        }

        @Bean
        SecurityChainCustomizer customizer() {
            return http ->
                    http.addFilterBefore(
                            (request, response, chain) -> {
                                ((HttpServletResponse) response).setHeader("X-Customized", "yes");
                                chain.doFilter(request, response);
                            },
                            CsrfFilter.class);
        }
    }

    @BeforeEach
    void createAccounts() {
        admin = createAccount("admin", AccountRole.ADMIN);
        sam = createAccount("sam", AccountRole.MEMBER);
    }

    @Test
    void letsAPhoneWithoutASessionReachItsUploadEndpoints() throws Exception {
        assertThat(anonymousStatus(post("/api/v1/mobile-scanner/upload/abc-123")))
                .isNotIn(401, 403);
        assertThat(anonymousStatus(get("/api/v1/mobile-scanner/validate-session/abc-123")))
                .isNotIn(401, 403);
        assertThat(anonymousStatus(get("/api/v1/mobile-scanner/files/abc-123"))).isEqualTo(401);
    }

    private int anonymousStatus(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/",
                "/api/v1/accounts/status",
                "/api/v1/config/app-config",
                "/api/v1/info/status",
                "/actuator/health"
            })
    void servesPublicRequestsWithoutSignIn(String path) throws Exception {
        read(path, null).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                ME,
                USERS,
                KEYS,
                "/api/v1/accounts/audit",
                "/api/v1/accounts/audit.csv",
                "/api/v1/spaces",
                "/api/v1/config/endpoints-enabled",
                "/api/v1/unknown",
                "/api/v1/unknown.js",
                "/actuator/env",
                "/actuator/loggers/a.js",
                "/v1/api-docs"
            })
    void refusesEverythingElseWithoutSignIn(String path) throws Exception {
        read(path, null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("sign_in_required"));
    }

    @Test
    void refusesToolsWithoutSignIn() throws Exception {
        send(HttpMethod.POST, TOOL, null, null).andExpect(status().isUnauthorized());
        send(HttpMethod.POST, "/api/v1/accounts/status", null, null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deniesMembersTheAdministratorEndpoints() throws Exception {
        MockHttpSession session = signIn("sam");

        for (String path :
                List.of(
                        USERS,
                        "/api/v1/accounts/audit",
                        "/api/v1/accounts/audit.csv",
                        "/actuator/env")) {
            read(path, session)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("forbidden"));
        }
        Map<String, Object> promotion = Map.of("role", "ADMIN");
        send(HttpMethod.PATCH, USERS + "/" + sam.getId(), session, promotion)
                .andExpect(status().isForbidden());
        send(HttpMethod.PATCH, ME, session, promotion).andExpect(status().isOk());
        send(HttpMethod.POST, "/api/v1/settings/update-enable-analytics", session, null)
                .andExpect(status().isForbidden());
        assertThat(accounts.findById(sam.getId()).orElseThrow().getRole())
                .isEqualTo(AccountRole.MEMBER);
    }

    @Test
    void appliesARoleChangeToOpenSessions() throws Exception {
        MockHttpSession session = signIn("sam");

        accountService.update(
                sam.getId(), new AccountService.Changes(null, null, AccountRole.ADMIN, null));
        read(USERS, session).andExpect(status().isOk());

        accountService.update(
                sam.getId(), new AccountService.Changes(null, null, AccountRole.MEMBER, null));
        read(USERS, session).andExpect(status().isForbidden());
    }

    @Test
    void endsSessionsAndKeysOfADisabledAccount() throws Exception {
        MockHttpSession session = signIn("sam");
        String key = createKey(session);
        MockHttpSession adminSession = signIn("admin");
        callTool(key).andExpect(status().isOk());

        setEnabled(adminSession, false);
        send(HttpMethod.POST, TOOL, session, null).andExpect(status().isUnauthorized());
        assertThat(session.isInvalid()).isTrue();
        callTool(key).andExpect(status().isUnauthorized());
        attemptSignIn("sam", PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void doesNotReviveASessionWhenTheAccountIsEnabledAgain() throws Exception {
        MockHttpSession session = signIn("sam");
        MockHttpSession adminSession = signIn("admin");

        setEnabled(adminSession, false);
        setEnabled(adminSession, true);

        read(ME, session).andExpect(status().isUnauthorized());
        signIn("sam");
    }

    private void setEnabled(MockHttpSession adminSession, boolean enabled) throws Exception {
        send(HttpMethod.PATCH, USERS + "/" + sam.getId(), adminSession, Map.of("enabled", enabled))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(enabled));
    }

    @Test
    void protectsTheLastAdministrator() throws Exception {
        MockHttpSession session = signIn("admin");
        String path = USERS + "/" + admin.getId();

        for (Map<String, Object> change :
                List.<Map<String, Object>>of(Map.of("role", "MEMBER"), Map.of("enabled", false))) {
            send(HttpMethod.PATCH, path, session, change)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("last_admin"));
        }
        send(HttpMethod.DELETE, path, session, null).andExpect(status().isConflict());
        read(USERS, session).andExpect(status().isOk());
    }

    @Test
    void managesAccounts() throws Exception {
        MockHttpSession session = signIn("admin");
        String id =
                bodyOf(
                                send(
                                                HttpMethod.POST,
                                                USERS,
                                                session,
                                                Map.of("username", "kim", "password", PASSWORD))
                                        .andExpect(status().isCreated())
                                        .andExpect(jsonPath("$.role").value("MEMBER"))
                                        .andExpect(jsonPath("$.mustChangePassword").value(true)))
                        .get("id")
                        .asString();
        read(USERS, session)
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[1].username").value("kim"));

        send(HttpMethod.DELETE, USERS + "/" + id, session, null).andExpect(status().isNoContent());
        send(HttpMethod.DELETE, USERS + "/" + id, session, null).andExpect(status().isNotFound());
        AccountEvent event = events.last(AccountEvent.ACCOUNT_DELETED);
        assertThat(event.actor()).isEqualTo("admin");
        assertThat(event.target()).isEqualTo("kim");
    }

    @Test
    void holdsAnAccountToChoosingANewPassword() throws Exception {
        MockHttpSession before = signIn("sam");
        String temporary = "temporary password";
        send(
                        HttpMethod.POST,
                        USERS + "/" + sam.getId() + "/password",
                        signIn("admin"),
                        Map.of("password", temporary))
                .andExpect(status().isNoContent());
        read(ME, before).andExpect(status().isUnauthorized());

        MockHttpSession session = signIn("sam", temporary);
        read(ME, session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true));
        send(HttpMethod.POST, TOOL, session, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("password_change_required"));

        MockHttpSession renewed =
                sessionOf(
                        changePassword(session, temporary, "my own long password")
                                .andExpect(status().isNoContent()));
        send(HttpMethod.POST, TOOL, renewed, null).andExpect(status().isOk());
    }

    @Test
    void endsOtherSessionsWhenThePasswordChanges() throws Exception {
        MockHttpSession here = signIn("sam");
        MockHttpSession elsewhere = signIn("sam");
        changePassword(here, "not the password", "my own long password")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("current_password_wrong"));

        MockHttpSession renewed =
                sessionOf(
                        changePassword(here, PASSWORD, "my own long password")
                                .andExpect(status().isNoContent()));

        assertThat(renewed.getId()).isNotEqualTo(here.getId());
        read(ME, renewed).andExpect(status().isOk());
        read(ME, elsewhere).andExpect(status().isUnauthorized());
        attemptSignIn("sam", PASSWORD).andExpect(status().isUnauthorized());
    }

    private ResultActions changePassword(
            MockHttpSession session, String current, String replacement) throws Exception {
        return send(
                HttpMethod.POST,
                ME + "/password",
                session,
                Map.of("currentPassword", current, "newPassword", replacement));
    }

    @Test
    void dropsAnAuthenticationThisModuleDidNotMake() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(
                        UsernamePasswordAuthenticationToken.authenticated(
                                "admin", null, List.of(() -> "ROLE_ADMIN"))));

        read(USERS, session).andExpect(status().isUnauthorized());
    }

    @Test
    void appliesCustomizersAndProvidersContributedByBeans() throws Exception {
        read("/api/v1/accounts/status", null)
                .andExpect(header().string("X-Customized", "yes"))
                .andExpect(jsonPath("$.providers[0].id").value("acme"))
                .andExpect(jsonPath("$.providers[0].label").value("Acme"));
    }

    @Test
    void sendsTheConfiguredFrameHeaderAndNoHsts() throws Exception {
        mvc.perform(post(TOOL).secure(true).header("X-API-KEY", createKey(signIn("sam"))))
                .andExpect(content().string("sam"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().doesNotExist("Strict-Transport-Security"));
    }

    @Test
    void answersNotFoundForAnUnknownAccount() throws Exception {
        send(
                        HttpMethod.PATCH,
                        USERS + "/" + UUID.randomUUID(),
                        signIn("admin"),
                        Map.of("email", "a@example.com"))
                .andExpect(status().isNotFound());
    }
}
