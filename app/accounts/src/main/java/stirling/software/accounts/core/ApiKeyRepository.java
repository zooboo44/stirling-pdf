package stirling.software.accounts.core;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ApiKeyRepository extends JpaRepository<ApiKey, UUID> {

    @Query("select k from ApiKey k join fetch k.account where k.hash = :hash")
    Optional<ApiKey> findWithAccount(String hash);

    List<ApiKey> findByAccountIdOrderByCreatedAtDesc(UUID accountId);

    Optional<ApiKey> findByIdAndAccountId(UUID id, UUID accountId);

    @Modifying
    @Query("update ApiKey k set k.lastUsedAt = :at where k.id = :id")
    void updateLastUsedAt(UUID id, Instant at);

    @Modifying
    @Query("delete from ApiKey k where k.account.id = :accountId")
    void deleteByAccountId(UUID accountId);
}
