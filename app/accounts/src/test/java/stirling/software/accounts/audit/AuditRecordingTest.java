package stirling.software.accounts.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AccountEvents;
import stirling.software.accounts.core.AccountRole;
import stirling.software.accounts.core.AuditRecord;
import stirling.software.common.model.enumeration.Role;
import stirling.software.common.service.UserServiceInterface;

import tools.jackson.databind.JsonNode;

class AuditRecordingTest extends AuditTestSupport {

    @Autowired private AccountEvents accountEvents;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserServiceInterface users;

    private AuditRecord only(String action) {
        List<AuditRecord> found = stored(action);
        assertThat(found).hasSize(1);
        return found.getFirst();
    }

    private JsonNode detailsOf(AuditRecord entry) {
        return json.readTree(entry.getDetails());
    }

    @Test
    void recordsAccountChangesAndSignIns() throws Exception {
        createAccount("sam", AccountRole.MEMBER);
        signIn("sam");
        attemptSignIn("sam", "not the password").andExpect(status().isUnauthorized());
        attemptSignIn("nobody", "not the password").andExpect(status().isUnauthorized());

        AuditRecord created = only(AccountEvent.ACCOUNT_CREATED);
        assertThat(created.getTarget()).isEqualTo("sam");
        assertThat(created.getOutcome()).isEqualTo(AccountEvent.Outcome.SUCCESS);
        assertThat(detailsOf(created).get("role").asString()).isEqualTo("MEMBER");

        List<AuditRecord> signIns = stored(AccountEvent.SIGN_IN);
        assertThat(signIns)
                .extracting(AuditRecord::getOutcome)
                .containsExactly(
                        AccountEvent.Outcome.SUCCESS,
                        AccountEvent.Outcome.FAILURE,
                        AccountEvent.Outcome.FAILURE);
        assertThat(signIns)
                .extracting(AuditRecord::getActor)
                .containsExactly("sam", "sam", AccountEvent.ANONYMOUS);
        assertThat(signIns).extracting(AuditRecord::getClientIp).containsOnly("127.0.0.1");
    }

    @Test
    void recordsAChangeOnlyIfItIsCommitted() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(
                status -> {
                    createAccount("gone", AccountRole.MEMBER);
                    accountEvents.failed("space.refused", "gone", Map.of());
                    status.setRollbackOnly();
                });
        transaction.executeWithoutResult(status -> createAccount("kept", AccountRole.MEMBER));

        assertThat(stored())
                .extracting(AuditRecord::getAction, AuditRecord::getTarget)
                .containsExactly(
                        tuple("space.refused", "gone"),
                        tuple(AccountEvent.ACCOUNT_CREATED, "kept"));
    }

    @Test
    void recordsToolRequestsWithTheWayTheCallerSignedIn() throws Exception {
        Account sam = createAccount("sam", AccountRole.MEMBER);
        MockHttpSession session = signIn("sam");
        String key = createKey(session);

        send(HttpMethod.POST, TOOL, session, null).andExpect(status().isOk());
        callTool(key).andExpect(status().isOk());
        callTool(users.getApiKeyForUser(sam.getUsername())).andExpect(status().isOk());
        callTool(users.getApiKeyForUser(Role.INTERNAL_API_USER.getRoleId()))
                .andExpect(status().isOk());

        List<AuditRecord> requests = stored(ToolRequestFilter.TOOL_REQUEST);
        assertThat(requests)
                .extracting(entry -> detailsOf(entry).get("via").asString())
                .containsExactly("session", "key", "internal", "internal");
        assertThat(requests)
                .extracting(AuditRecord::getActor)
                .containsExactly("sam", "sam", "sam", AccountEvent.SYSTEM);
        AuditRecord first = requests.getFirst();
        assertThat(first.getTarget()).isEqualTo(TOOL);
        assertThat(first.getOutcome()).isEqualTo(AccountEvent.Outcome.SUCCESS);
        assertThat(first.getClientIp()).isEqualTo("127.0.0.1");
        assertThat(detailsOf(first).propertyNames())
                .containsExactlyInAnyOrder("method", "status", "durationMs", "via");
        assertThat(detailsOf(first).get("method").asString()).isEqualTo("POST");
        assertThat(detailsOf(first).get("status").asInt()).isEqualTo(200);
        assertThat(detailsOf(first).get("durationMs").asLong()).isNotNegative();
    }

    @Test
    void recordsToolRequestsThatSecurityRefuses() throws Exception {
        createAccount("sam", AccountRole.MEMBER);
        MockHttpSession session = signIn("sam");

        send(HttpMethod.POST, TOOL, null, null).andExpect(status().isUnauthorized());
        callTool("not-a-key").andExpect(status().isUnauthorized());
        mvc.perform(post(TOOL).session(session)).andExpect(status().isForbidden());

        List<AuditRecord> requests = stored(ToolRequestFilter.TOOL_REQUEST);
        assertThat(requests)
                .extracting(AuditRecord::getActor)
                .containsExactly(AccountEvent.ANONYMOUS, AccountEvent.ANONYMOUS, "sam");
        assertThat(requests)
                .extracting(entry -> detailsOf(entry).get("status").asInt())
                .containsExactly(401, 401, 403);
        assertThat(requests)
                .extracting(AuditRecord::getOutcome)
                .containsOnly(AccountEvent.Outcome.FAILURE);
    }

    @Test
    void leavesOutRequestsThatAreNotForATool() throws Exception {
        createAccount("admin", AccountRole.ADMIN);
        MockHttpSession session = signIn("admin");

        read("/api/v1/config/endpoints-enabled", session);
        read(TOOL, session);
        read("/", session);
        read("/api/v1/accounts/audit", session);
        send(HttpMethod.PATCH, ME, session, Map.of("displayName", "Admin"));
        send(HttpMethod.POST, "/api/v1/settings/update-enable-analytics", session, null);
        send(HttpMethod.DELETE, "/api/v1/general/job/123", session, null);
        send(HttpMethod.POST, "/api/v1/mobile-scanner/upload/secret-session", session, null);
        send(HttpMethod.POST, "/api/v1/misc/no-such-tool-my-file.pdf", session, null);

        assertThat(stored(ToolRequestFilter.TOOL_REQUEST)).isEmpty();
    }

    @Test
    void storesNoSecretsFileNamesOrFormValues() throws Exception {
        createAccount("admin", AccountRole.ADMIN);
        MockHttpSession session = signIn("admin");
        String key = createKey(session);
        attemptSignIn("admin", "mistyped-secret");
        attemptSignIn("typed-in-wrong-field", PASSWORD);
        mvc.perform(
                        multipart(TOOL + "?token=query-secret")
                                .file("fileInput", "file-content".getBytes())
                                .param("password", "form-secret")
                                .header("X-API-KEY", key))
                .andExpect(status().isOk());

        assertThat(stored())
                .isNotEmpty()
                .allSatisfy(
                        entry ->
                                assertThat(
                                                entry.getActor()
                                                        + entry.getTarget()
                                                        + entry.getDetails())
                                        .doesNotContain(
                                                PASSWORD,
                                                key,
                                                "mistyped-secret",
                                                "typed-in-wrong-field",
                                                "query-secret",
                                                "file-content",
                                                "fileInput",
                                                "form-secret"));
    }

    @Test
    void storesEveryRecordOfConcurrentRequests() throws Exception {
        createAccount("sam", AccountRole.MEMBER);
        String key = createKey(signIn("sam"));
        int callers = 40; // several times the size of the connection pool
        List<Future<?>> calls = new ArrayList<>();
        try (ExecutorService threads = Executors.newFixedThreadPool(callers)) {
            for (int i = 0; i < callers; i++) {
                String username = "user" + i;
                calls.add(
                        threads.submit(
                                () -> {
                                    createAccount(username, AccountRole.MEMBER);
                                    for (int call = 0; call < 10; call++) {
                                        callTool(key).andExpect(status().isOk());
                                    }
                                    return null;
                                }));
            }
        }
        for (Future<?> call : calls) {
            call.get();
        }

        List<AuditRecord> all = stored();
        assertThat(all)
                .filteredOn(entry -> entry.getAction().equals(ToolRequestFilter.TOOL_REQUEST))
                .hasSize(callers * 10);
        assertThat(all)
                .filteredOn(entry -> entry.getAction().equals(AccountEvent.ACCOUNT_CREATED))
                .extracting(AuditRecord::getTarget)
                .doesNotHaveDuplicates()
                .hasSize(callers + 1);
    }

    @Test
    void servesRequestsWhileRecordsCannotBeStored() throws Exception {
        createAccount("sam", AccountRole.MEMBER);
        MockHttpSession session = signIn("sam");
        stored();
        jdbc.execute("alter table audit_records rename to audit_records_away");
        try {
            send(HttpMethod.POST, TOOL, session, null).andExpect(status().isOk());
            signIn("sam");
            createAccount("kim", AccountRole.MEMBER);
            assertThat(accounts.findAll()).hasSize(2);
            // Long enough for the writer to try and fail.
            Thread.sleep(500);
        } finally {
            jdbc.execute("alter table audit_records_away rename to audit_records");
        }

        send(HttpMethod.POST, TOOL, session, null).andExpect(status().isOk());

        assertThat(detailsOf(only(AuditLog.GAP)).get("count").asInt()).isEqualTo(3);
        assertThat(stored(ToolRequestFilter.TOOL_REQUEST)).hasSize(1);
    }
}
