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
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "accounts")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Setter(AccessLevel.NONE)
    private UUID id;

    /** Never changes after creation: jobs and saved signatures are filed under this name. */
    @Column(nullable = false, updatable = false, length = Usernames.MAX_LENGTH)
    @Setter(AccessLevel.NONE)
    private String username;

    /** {@link Usernames#key} of the username; carries the case-insensitive uniqueness. */
    @Column(nullable = false, updatable = false, unique = true, length = 200)
    @Setter(AccessLevel.NONE)
    private String usernameKey;

    @Column(length = 200)
    private String displayName;

    @Column(length = 320)
    private String email;

    /** Null for an account that can only sign in through an external provider. */
    @Column(length = 500)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @JavaType(UncheckedEnum.Role.class)
    @Column(nullable = false, length = 20)
    private AccountRole role = AccountRole.MEMBER;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(nullable = false)
    private boolean mustChangePassword;

    @Column(nullable = false)
    private int failedAttempts;

    private Instant lockedUntil;

    @Column(nullable = false, updatable = false)
    @Setter(AccessLevel.NONE)
    private Instant createdAt;

    private Instant lastSignInAt;

    /** A session is valid only while it carries the current value. */
    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private int sessionVersion;

    Account(String username, Instant createdAt) {
        this.username = username;
        this.usernameKey = Usernames.key(username);
        this.createdAt = createdAt;
    }

    /** Signs the account out of every open session. */
    public void revokeSessions() {
        sessionVersion++;
    }

    public boolean isLockedAt(Instant instant) {
        return lockedUntil != null && lockedUntil.isAfter(instant);
    }

    public boolean isActiveAdmin() {
        return enabled && role == AccountRole.ADMIN;
    }
}
