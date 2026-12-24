package stirling.software.accounts.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.support.TransactionOperations;

import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AuditRecord;
import stirling.software.accounts.core.AuditRecordRepository;

import tools.jackson.databind.ObjectMapper;

class AuditLogTest {

    private final AuditRecordRepository repository = mock(AuditRecordRepository.class);
    private final List<AuditRecord> stored = new CopyOnWriteArrayList<>();
    private volatile Consumer<List<AuditRecord>> beforeSave = batch -> {};
    private AuditLog auditLog;

    @BeforeEach
    void collectWhatIsSaved() {
        when(repository.saveAll(any()))
                .thenAnswer(
                        invocation -> {
                            List<AuditRecord> batch = invocation.getArgument(0);
                            beforeSave.accept(batch);
                            stored.addAll(batch);
                            return batch;
                        });
    }

    @AfterEach
    void close() throws InterruptedException {
        auditLog.close();
    }

    private void open(int capacity, int reserved) {
        auditLog =
                new AuditLog(
                        repository,
                        TransactionOperations.withoutTransaction(),
                        new ObjectMapper(),
                        Clock.systemUTC(),
                        capacity,
                        reserved);
    }

    private static AccountEvent event(String action) {
        return new AccountEvent(
                "sam", action, null, AccountEvent.Outcome.SUCCESS, null, Map.of("a", 1));
    }

    private List<String> storedActions() {
        return stored.stream().map(AuditRecord::getAction).toList();
    }

    @Test
    void storesWhatIsQueuedBeforeClosing() throws InterruptedException {
        open(1_000, 0);
        for (int i = 0; i < 500; i++) {
            auditLog.addToolRequest(event("tool." + i));
        }

        auditLog.close();

        assertThat(storedActions()).hasSize(500).startsWith("tool.0").endsWith("tool.499");
    }

    @Test
    void doesNotAcceptRecordsOnceClosed() throws InterruptedException {
        open(10, 0);
        auditLog.close();

        auditLog.addAccountEvent(event("late.event"));

        assertThat(stored).isEmpty();
    }

    @Test
    void keepsRoomForAccountEventsAndReportsWhatItDropped() throws InterruptedException {
        CountDownLatch writing = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        beforeSave =
                batch -> {
                    writing.countDown();
                    awaitQuietly(release);
                };
        open(10, 4);
        auditLog.addToolRequest(event("tool.first"));
        writing.await();

        for (int i = 0; i < 50; i++) {
            auditLog.addToolRequest(event("tool.request"));
        }
        for (int i = 0; i < 4; i++) {
            auditLog.addAccountEvent(event("account.updated"));
        }
        release.countDown();
        auditLog.close();

        assertThat(storedActions())
                .containsOnlyOnce(AuditLog.GAP)
                .filteredOn(action -> !action.equals(AuditLog.GAP))
                .hasSize(11)
                .filteredOn("account.updated"::equals)
                .hasSize(4);
        assertThat(stored)
                .filteredOn(entry -> entry.getAction().equals(AuditLog.GAP))
                .extracting(AuditRecord::getDetails)
                .containsExactly("{\"count\":44}");
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void retriesUntilTheDatabaseIsBack() {
        AtomicInteger attempts = new AtomicInteger();
        beforeSave =
                batch -> {
                    if (attempts.incrementAndGet() < 3) {
                        throw new CannotCreateTransactionException("down");
                    }
                };
        open(10, 0);

        auditLog.addAccountEvent(event("account.updated"));

        await().untilAsserted(() -> assertThat(storedActions()).containsExactly("account.updated"));
        assertThat(attempts).hasValue(3);
    }

    @Test
    void losesOnlyTheRecordTheDatabaseRefuses() throws InterruptedException {
        beforeSave =
                batch -> {
                    if (batch.stream().anyMatch(entry -> entry.getAction().equals("bad.one"))) {
                        throw new DataIntegrityViolationException("refused");
                    }
                };
        open(10, 0);
        auditLog.addAccountEvent(event("good.one"));
        auditLog.addAccountEvent(event("bad.one"));
        auditLog.addAccountEvent(event("good.two"));

        auditLog.close();

        assertThat(storedActions()).containsExactlyInAnyOrder("good.one", "good.two", AuditLog.GAP);
    }

    @Test
    void fitsValuesToTheirColumns() throws InterruptedException {
        open(10, 0);
        auditLog.addAccountEvent(
                new AccountEvent(
                        "a".repeat(300),
                        "account.updated",
                        "t".repeat(AuditRecord.MAX_TARGET_LENGTH - 1) + "\uD83D\uDE00",
                        AccountEvent.Outcome.SUCCESS,
                        "1".repeat(100),
                        Map.of("text", "x".repeat(AuditRecord.MAX_DETAILS_LENGTH))));
        auditLog.close();

        AuditRecord entry = stored.getFirst();
        assertThat(entry.getActor()).hasSize(200);
        assertThat(entry.getTarget()).isEqualTo("t".repeat(AuditRecord.MAX_TARGET_LENGTH - 1));
        assertThat(entry.getClientIp()).hasSize(64);
        assertThat(entry.getDetails()).isEqualTo("{\"omitted\":true}");
    }
}
