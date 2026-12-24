package stirling.software.accounts.core;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "account_api_keys")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ApiKey {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", updatable = false)
    private Account account;

    @Column(nullable = false, length = 100)
    private String label;

    /** The first characters of the key, so its owner can tell keys apart. */
    @Column(nullable = false, updatable = false, length = 20)
    private String prefix;

    /** SHA-256 of the whole key, as lowercase hex. */
    @Column(name = "key_hash", nullable = false, updatable = false, unique = true, length = 64)
    private String hash;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    private Instant lastUsedAt;

    /** Null for a key that does not expire. */
    @Column(updatable = false)
    private Instant expiresAt;

    public ApiKey(
            Account account,
            String label,
            String prefix,
            String hash,
            Instant createdAt,
            Instant expiresAt) {
        this.account = account;
        this.label = label;
        this.prefix = prefix;
        this.hash = hash;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public boolean isExpiredAt(Instant instant) {
        return expiresAt != null && !expiresAt.isAfter(instant);
    }
}
