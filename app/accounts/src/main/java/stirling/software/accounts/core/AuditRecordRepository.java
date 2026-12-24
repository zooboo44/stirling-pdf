package stirling.software.accounts.core;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AuditRecordRepository
        extends JpaRepository<AuditRecord, UUID>, JpaSpecificationExecutor<AuditRecord> {

    /** Returns how many records were deleted. */
    @Modifying
    @Query("delete from AuditRecord r where r.at < :cutoff")
    int deleteOlderThan(Instant cutoff);
}
