package stirling.software.accounts.core;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.JavaType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Holds names rather than account references, so a record outlives the account it describes. */
@Getter
@Entity
@Table(
        name = "audit_records",
        indexes = {
            @Index(name = "audit_records_at", columnList = "recorded_at"),
            @Index(name = "audit_records_actor", columnList = "actor"),
            @Index(name = "audit_records_action", columnList = "action_name")
        })
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditRecord {

    public static final int MAX_TARGET_LENGTH = 500;
    public static final int MAX_DETAILS_LENGTH = 8000;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant at;

    @Column(updatable = false, length = 200)
    private String actor;

    @Column(name = "action_name", nullable = false, updatable = false, length = 100)
    private String action;

    @Column(updatable = false, length = MAX_TARGET_LENGTH)
    private String target;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @JavaType(UncheckedEnum.Outcome.class)
    @Column(nullable = false, updatable = false, length = 20)
    private AccountEvent.Outcome outcome;

    @Column(updatable = false, length = 64)
    private String clientIp;

    /** A JSON object, or null. */
    @Column(updatable = false, length = MAX_DETAILS_LENGTH)
    private String details;

    public AuditRecord(
            Instant at,
            String actor,
            String action,
            String target,
            AccountEvent.Outcome outcome,
            String clientIp,
            String details) {
        this.at = at;
        this.actor = actor;
        this.action = action;
        this.target = target;
        this.outcome = outcome;
        this.clientIp = clientIp;
        this.details = details;
    }
}
