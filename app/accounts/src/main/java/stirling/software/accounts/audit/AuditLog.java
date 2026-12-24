package stirling.software.accounts.audit;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.annotation.PreDestroy;

import lombok.extern.slf4j.Slf4j;

import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AuditRecord;
import stirling.software.accounts.core.AuditRecordRepository;
import stirling.software.accounts.core.ConditionalOnLogin;

import tools.jackson.databind.ObjectMapper;

/**
 * Stores audit records on a thread of its own. Adding one never blocks and never throws, so a slow
 * or broken database cannot hold up or fail the request being recorded.
 *
 * <p>The request thread must not write: after a commit it still holds its connection, and requests
 * each waiting for a second one would empty the pool.
 *
 * <p>Records wait in memory, so a crash loses the last moments. Records that cannot be stored are
 * counted, and the count is itself recorded as {@link #GAP} once storing works again.
 */
@Slf4j
@Component
@ConditionalOnLogin
class AuditLog {

    static final String GAP = "audit.records_lost";

    private static final int CAPACITY = 10_000;

    // Only account events may use the last places, so that a flood of tool requests cannot push out
    // the record of a changed password.
    private static final int RESERVED = 1_000;

    private static final int BATCH_SIZE = 200;
    private static final Duration RETRY_DELAY = Duration.ofSeconds(1);
    private static final Duration FLUSH_TIMEOUT = Duration.ofSeconds(10);
    private static final String OMITTED_DETAILS = "{\"omitted\":true}";

    // Wakes the writer without interrupting it: an interrupt during file access makes H2 close the
    // database.
    private static final Entry WAKE_UP = new Entry(null, null, null, null, null, null, null);

    private final AuditRecordRepository records;
    private final TransactionOperations transactions;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final BlockingQueue<Entry> queue;
    private final int reserved;
    private final AtomicLong lost = new AtomicLong();
    private final CountDownLatch closing = new CountDownLatch(1);
    private final Thread writer;

    @Autowired
    AuditLog(
            AuditRecordRepository records,
            PlatformTransactionManager transactionManager,
            ObjectMapper objectMapper,
            Clock clock) {
        this(
                records,
                new TransactionTemplate(transactionManager),
                objectMapper,
                clock,
                CAPACITY,
                RESERVED);
    }

    AuditLog(
            AuditRecordRepository records,
            TransactionOperations transactions,
            ObjectMapper objectMapper,
            Clock clock,
            int capacity,
            int reserved) {
        this.records = records;
        this.transactions = transactions;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.queue = new ArrayBlockingQueue<>(capacity);
        this.reserved = reserved;
        this.writer = Thread.ofPlatform().name("audit-writer").daemon().start(this::write);
    }

    void addAccountEvent(AccountEvent event) {
        add(event, 0);
    }

    void addToolRequest(AccountEvent event) {
        add(event, reserved);
    }

    private void add(AccountEvent event, int placesToLeave) {
        boolean added =
                !isClosing()
                        && queue.remainingCapacity() > placesToLeave
                        && queue.offer(entryFor(event));
        if (!added && lost.getAndIncrement() == 0) {
            log.error("The audit queue is full or closed; records are being lost");
        }
    }

    private Entry entryFor(AccountEvent event) {
        return new Entry(
                clock.instant(),
                cut(event.actor(), 200),
                cut(event.action(), 100),
                cut(event.target(), AuditRecord.MAX_TARGET_LENGTH),
                event.outcome(),
                cut(event.clientIp(), 64),
                detailsOf(event));
    }

    private String detailsOf(AccountEvent event) {
        if (event.details().isEmpty()) {
            return null;
        }
        try {
            String text = objectMapper.writeValueAsString(event.details());
            // Cut short it would no longer be JSON.
            return text.length() <= AuditRecord.MAX_DETAILS_LENGTH ? text : OMITTED_DETAILS;
        } catch (RuntimeException e) {
            log.warn("Could not serialise the details of audit event {}", event.action(), e);
            return OMITTED_DETAILS;
        }
    }

    private static String cut(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        boolean splitsPair = Character.isHighSurrogate(value.charAt(maxLength - 1));
        return value.substring(0, splitsPair ? maxLength - 1 : maxLength);
    }

    private void write() {
        while (!(isClosing() && queue.isEmpty())) {
            List<Entry> batch = new ArrayList<>();
            try {
                batch.add(queue.take());
            } catch (InterruptedException e) {
                log.error("The audit writer was interrupted; no more records will be stored");
                return;
            }
            queue.drainTo(batch, BATCH_SIZE - 1);
            batch.removeIf(entry -> entry == WAKE_UP);
            if (!batch.isEmpty()) {
                store(batch);
                recordGap();
            }
        }
    }

    private void store(List<Entry> batch) {
        for (int attempt = 1; ; attempt++) {
            try {
                save(batch);
                return;
            } catch (CannotCreateTransactionException | DataAccessResourceFailureException e) {
                if (attempt == 1) {
                    log.warn("The audit database is unavailable; retrying", e);
                }
                if (closesWithin(RETRY_DELAY)) {
                    lose(batch.size(), e);
                    return;
                }
            } catch (RuntimeException e) {
                storeOneByOne(batch);
                return;
            }
        }
    }

    /** Keeps one record the database refuses from taking the rest of its batch with it. */
    private void storeOneByOne(List<Entry> batch) {
        int failures = 0;
        RuntimeException lastFailure = null;
        for (Entry entry : batch) {
            try {
                save(List.of(entry));
            } catch (RuntimeException e) {
                failures++;
                lastFailure = e;
            }
        }
        if (failures > 0) {
            lose(failures, lastFailure);
        }
    }

    private void lose(int count, RuntimeException cause) {
        lost.addAndGet(count);
        log.error("Could not store {} audit records", count, cause);
    }

    private void recordGap() {
        long count = lost.get();
        if (count == 0) {
            return;
        }
        AccountEvent gap =
                new AccountEvent(
                        AccountEvent.SYSTEM,
                        GAP,
                        null,
                        AccountEvent.Outcome.FAILURE,
                        null,
                        Map.of("count", count));
        try {
            save(List.of(entryFor(gap)));
            lost.addAndGet(-count);
        } catch (RuntimeException e) {
            log.debug("Could not record the gap in the audit log yet", e);
        }
    }

    private void save(List<Entry> entries) {
        transactions.executeWithoutResult(
                transaction -> records.saveAll(entries.stream().map(Entry::toRecord).toList()));
    }

    private boolean isClosing() {
        return closing.getCount() == 0;
    }

    private boolean closesWithin(Duration delay) {
        try {
            return closing.await(delay.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return true;
        }
    }

    /** Runs after the web server has stopped and before the database closes. */
    @PreDestroy
    void close() throws InterruptedException {
        closing.countDown();
        // Fails only when the queue is full, and then the writer is not waiting for work.
        queue.offer(WAKE_UP);
        if (!writer.join(FLUSH_TIMEOUT)) {
            log.error("Stopped with {} audit records not stored", queue.size());
        }
    }

    /**
     * What will become a record. Every attempt to store needs a new {@link AuditRecord}: a failed
     * one leaves its id set, and the repository would then take it for an existing row.
     */
    private record Entry(
            Instant at,
            String actor,
            String action,
            String target,
            AccountEvent.Outcome outcome,
            String clientIp,
            String details) {

        AuditRecord toRecord() {
            return new AuditRecord(at, actor, action, target, outcome, clientIp, details);
        }
    }
}
