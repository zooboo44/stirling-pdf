package stirling.software.accounts.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import stirling.software.accounts.AccountsIntegrationTest;
import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AuditRecord;
import stirling.software.accounts.core.AuditRecordRepository;

/** Uses a database of its own, so no other test's context writes audit records into it. */
abstract class AuditTestSupport extends AccountsIntegrationTest {

    private static final String MARKER = "test.marker";

    @Autowired protected AuditRecordRepository records;
    @Autowired protected AuditLog auditLog;

    @DynamicPropertySource
    static void ownDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:audit;DB_CLOSE_DELAY=-1");
    }

    @BeforeEach
    void emptyAuditLog() {
        stored();
        records.deleteAll();
    }

    /** Waits until everything queued so far is stored, and returns it oldest first. */
    protected List<AuditRecord> stored() {
        auditLog.addAccountEvent(
                new AccountEvent("test", MARKER, null, AccountEvent.Outcome.SUCCESS, null, null));
        await().untilAsserted(
                        () ->
                                assertThat(records.findAll())
                                        .extracting(AuditRecord::getAction)
                                        .contains(MARKER));
        records.deleteAll(
                records.findAll().stream()
                        .filter(entry -> entry.getAction().equals(MARKER))
                        .toList());
        return records.findAll(Sort.by("at"));
    }

    protected List<AuditRecord> stored(String action) {
        return stored().stream().filter(entry -> entry.getAction().equals(action)).toList();
    }
}
