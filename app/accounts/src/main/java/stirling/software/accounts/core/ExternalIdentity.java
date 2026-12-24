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
import jakarta.persistence.UniqueConstraint;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(
        name = "account_identities",
        uniqueConstraints = @UniqueConstraint(columnNames = {"provider", "subject"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExternalIdentity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, updatable = false, length = 100)
    private String provider;

    @Column(nullable = false, updatable = false, length = 255)
    private String subject;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", updatable = false)
    private Account account;

    @Column(nullable = false, updatable = false)
    private Instant linkedAt;

    ExternalIdentity(String provider, String subject, Account account, Instant linkedAt) {
        this.provider = provider;
        this.subject = subject;
        this.account = account;
        this.linkedAt = linkedAt;
    }
}
