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
import lombok.Setter;

@Getter
@Entity
@Table(
        name = "space_members",
        uniqueConstraints = @UniqueConstraint(columnNames = {"space_id", "account_id"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SpaceMember {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "space_id", updatable = false)
    private Space space;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", updatable = false)
    private Account account;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @JavaType(UncheckedEnum.MemberRole.class)
    @Column(name = "member_role", nullable = false, length = 20)
    private SpaceRole role;

    @Column(nullable = false, updatable = false)
    private Instant addedAt;

    public SpaceMember(Space space, Account account, SpaceRole role, Instant addedAt) {
        this.space = space;
        this.account = account;
        this.role = role;
        this.addedAt = addedAt;
    }
}
