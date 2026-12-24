package stirling.software.accounts.core;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ExternalIdentityRepository extends JpaRepository<ExternalIdentity, UUID> {

    @Query(
            "select i from ExternalIdentity i join fetch i.account"
                    + " where i.provider = :provider and i.subject = :subject")
    Optional<ExternalIdentity> findWithAccount(String provider, String subject);

    List<ExternalIdentity> findByAccountIdOrderByLinkedAtAsc(UUID accountId);

    Optional<ExternalIdentity> findByIdAndAccountId(UUID id, UUID accountId);

    @Modifying
    @Query("delete from ExternalIdentity i where i.account.id = :accountId")
    void deleteByAccountId(UUID accountId);
}
