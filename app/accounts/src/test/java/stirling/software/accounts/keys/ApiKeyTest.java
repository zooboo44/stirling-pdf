package stirling.software.accounts.keys;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import stirling.software.accounts.AccountsIntegrationTest;
import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AccountRole;
import stirling.software.accounts.core.AccountService;
import stirling.software.accounts.core.ApiKey;
import stirling.software.accounts.core.ApiKeyRepository;
import stirling.software.common.service.UserServiceInterface;

class ApiKeyTest extends AccountsIntegrationTest {

    @Autowired private ApiKeyRepository apiKeys;
    @Autowired private UserServiceInterface users;

    private Account sam;

    @BeforeEach
    void createAccounts() {
        createAccount("admin", AccountRole.ADMIN);
        sam = createAccount("sam", AccountRole.MEMBER);
    }

    @Test
    void showsAKeyOnceAndStoresOnlyItsHash() throws Exception {
        MockHttpSession session = signIn("sam");
        String key = createKey(session);

        ApiKey stored = apiKeys.findAll().getFirst();
        assertThat(stored.getHash()).isEqualTo(SecretHash.of(key)).doesNotContain(key);
        assertThat(key).startsWith(stored.getPrefix());
        read(KEYS, session)
                .andExpect(jsonPath("$[0].label").value("test"))
                .andExpect(jsonPath("$[0].prefix").value(stored.getPrefix()))
                .andExpect(jsonPath("$[0].key").doesNotExist())
                .andExpect(jsonPath("$[0].hash").doesNotExist());
        assertThat(events.last(AccountEvent.KEY_CREATED).toString()).doesNotContain(key);
    }

    @Test
    void authenticatesWithoutCsrfTokenOrSession() throws Exception {
        String key = createKey(signIn("sam"));

        ResultActions result =
                callTool(key).andExpect(status().isOk()).andExpect(content().string("sam"));

        assertThat(sessionOf(result)).isNull();
        assertThat(apiKeys.findAll().getFirst().getLastUsedAt()).isNotNull();
    }

    @Test
    void neverFallsBackToTheSessionWhenAKeyIsPresent() throws Exception {
        MockHttpSession session = signIn("sam");

        for (String key : new String[] {"wrong", "", "pdfk_wrong"}) {
            mvc.perform(post(TOOL).session(session).header("X-API-KEY", key))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void refusesExpiredAndRevokedKeys() throws Exception {
        MockHttpSession session = signIn("sam");
        String revoked = createKey(session);
        ApiKey stored = apiKeys.findAll().getFirst();
        String expired = SecretHash.newSecret(ApiKeyService.KEY_PREFIX);
        Instant past = Instant.now().minus(Duration.ofDays(1));
        apiKeys.save(new ApiKey(sam, "old", "pdfk_old", SecretHash.of(expired), past, past));

        callTool(expired).andExpect(status().isUnauthorized());
        send(HttpMethod.DELETE, KEYS + "/" + stored.getId(), signIn("admin"), null)
                .andExpect(status().isNotFound());
        callTool(revoked).andExpect(status().isOk());
        send(HttpMethod.DELETE, KEYS + "/" + stored.getId(), session, null)
                .andExpect(status().isNoContent());
        callTool(revoked).andExpect(status().isUnauthorized());
    }

    @Test
    void checksTheLabelAndExpiry() throws Exception {
        MockHttpSession session = signIn("sam");

        send(HttpMethod.POST, KEYS, session, Map.of("label", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("key_label_invalid"));
        send(
                        HttpMethod.POST,
                        KEYS,
                        session,
                        Map.of("label", "x", "expiresAt", "2020-01-01T00:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("key_expiry_past"));
    }

    @Test
    void doesNotLetAKeyCreateAnother() throws Exception {
        String key = createKey(signIn("sam"));

        mvc.perform(
                        post(KEYS)
                                .header("X-API-KEY", key)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"label\":\"another\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("session_required"));
    }

    @Test
    void deletesKeysWhenAnAdministratorResetsThePassword() throws Exception {
        String key = createKey(signIn("sam"));

        accountService.resetPassword(sam.getId(), "another long password");

        callTool(key).andExpect(status().isUnauthorized());
        accountService.changePassword(sam.getId(), "yet another password");
        callTool(key).andExpect(status().isUnauthorized());
        assertThat(events.last(AccountEvent.PASSWORD_RESET).details())
                .containsEntry("keysRevoked", 1);
    }

    @Test
    void doesNotLetAnAdministratorsKeyManageAccounts() throws Exception {
        String key = createKey(signIn("admin"));
        String user = USERS + "/" + sam.getId();

        for (MockHttpServletRequestBuilder change :
                List.of(
                        patch("/api/v1/accounts/me").content("{\"displayName\":\"x\"}"),
                        post("/api/v1/accounts/me/password").content("{}"),
                        post(USERS).content("{\"username\":\"extra\"}"),
                        patch(user).content("{\"role\":\"ADMIN\"}"),
                        delete(user),
                        post(user + "/password").content("{\"password\":\"a long password\"}"))) {
            mvc.perform(change.header("X-API-KEY", key).contentType(MediaType.APPLICATION_JSON))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("session_required"));
        }
        mvc.perform(get(USERS).header("X-API-KEY", key)).andExpect(status().isOk());
    }

    @Test
    void givesAKeyItsOwnersRole() throws Exception {
        mvc.perform(get(USERS).header("X-API-KEY", createKey(signIn("sam"))))
                .andExpect(status().isForbidden());
        mvc.perform(get(USERS).header("X-API-KEY", createKey(signIn("admin"))))
                .andExpect(status().isOk());
    }

    @Test
    void acceptsTheLoopbackCredentialForTools() throws Exception {
        callTool(users.getApiKeyForUser("sam"))
                .andExpect(status().isOk())
                .andExpect(content().string("sam"));
        callTool(users.getApiKeyForUser(UserServiceInterface.INTERNAL_USER))
                .andExpect(status().isOk())
                .andExpect(content().string(UserServiceInterface.INTERNAL_USER));
        assertThat(apiKeys.count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"192.0.2.10", "10.0.0.5", "::ffff:192.0.2.10", "2001:db8::1"})
    void refusesTheLoopbackCredentialFromAnotherAddress(String address) throws Exception {
        String credential = users.getApiKeyForUser("sam");

        mvc.perform(
                        post(TOOL)
                                .header("X-API-KEY", credential)
                                .with(
                                        request -> {
                                            request.setRemoteAddr(address);
                                            return request;
                                        }))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"X-Forwarded-For", "Forwarded", "X-Real-IP"})
    void refusesTheLoopbackCredentialWhenTheAddressIsOnlyClaimed(String header) throws Exception {
        mvc.perform(
                        post(TOOL)
                                .header("X-API-KEY", users.getApiKeyForUser("sam"))
                                .header(header, "127.0.0.1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void keepsTheLoopbackCredentialAwayFromAccountsAndSpaces() throws Exception {
        String credential = users.getApiKeyForUser("admin");

        for (String path : new String[] {ME, KEYS, USERS, "/api/v1/spaces"}) {
            mvc.perform(get(path).header("X-API-KEY", credential))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void refusesTheLoopbackCredentialOfADisabledAccount() throws Exception {
        String credential = users.getApiKeyForUser("sam");

        accountService.update(sam.getId(), new AccountService.Changes(null, null, null, false));

        callTool(credential).andExpect(status().isUnauthorized());
        assertThat(users.getApiKeyForUser("sam")).isNull();
        assertThat(users.getApiKeyForUser("nobody")).isNull();
    }

    @Test
    void answersQuestionsAboutUsers() {
        assertThat(users.getTotalUsersCount()).isEqualTo(2);
        assertThat(users.usernameExists("sam")).isTrue();
        assertThat(users.usernameExists("SAM")).isFalse();
        assertThat(users.getCurrentUsername()).isNull();
        assertThat(users.isCurrentUserAdmin()).isFalse();
        assertThat(users.getCurrentUserApiKey()).isNull();
    }
}
