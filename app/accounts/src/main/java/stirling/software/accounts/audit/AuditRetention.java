package stirling.software.accounts.audit;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import stirling.software.accounts.core.AuditRecordRepository;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.common.model.ApplicationProperties;

/** Deletes audit records older than {@code security.auditRetentionDays}. */
@Slf4j
@Component
@ConditionalOnLogin
@RequiredArgsConstructor
class AuditRetention {

    private final AuditRecordRepository records;
    private final ApplicationProperties properties;
    private final Clock clock;

    // Also soon after each start: a server switched off every night would never reach a fixed hour.
    @Scheduled(initialDelay = 5, fixedRate = 24 * 60, timeUnit = TimeUnit.MINUTES)
    @Transactional
    public void deleteExpired() {
        int days = properties.getSecurity().getAuditRetentionDays();
        if (days <= 0) {
            return;
        }
        int deleted = records.deleteOlderThan(clock.instant().minus(Duration.ofDays(days)));
        if (deleted > 0) {
            log.info("Deleted {} audit records older than {} days", deleted, days);
        }
    }
}
