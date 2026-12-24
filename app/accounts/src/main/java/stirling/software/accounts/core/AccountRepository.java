package stirling.software.accounts.core;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    /** Takes a {@link Usernames#key}, not the name as typed. */
    Optional<Account> findByUsernameKey(String usernameKey);

    List<Account> findAllByOrderByUsernameKeyAsc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> lockById(UUID id);

    /** Ordered by id so that concurrent callers take the row locks in the same order. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.role = :role order by a.id")
    List<Account> lockByRole(AccountRole role);

    @Modifying
    @Query("update Account a set a.lastSignInAt = :at where a.id = :id")
    void updateLastSignInAt(UUID id, Instant at);
}
