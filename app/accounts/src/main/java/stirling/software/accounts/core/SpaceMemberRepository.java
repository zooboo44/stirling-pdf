package stirling.software.accounts.core;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SpaceMemberRepository extends JpaRepository<SpaceMember, UUID> {

    @Query(
            "select m from SpaceMember m join fetch m.space"
                    + " where m.account.id = :accountId order by lower(m.space.name), m.space.id")
    List<SpaceMember> findWithSpaceByAccountId(UUID accountId);

    @Query(
            "select m from SpaceMember m join fetch m.account"
                    + " where m.space.id = :spaceId order by m.account.usernameKey")
    List<SpaceMember> findWithAccountBySpaceId(UUID spaceId);

    @Query(
            "select m from SpaceMember m join fetch m.space join fetch m.account"
                    + " where m.space.id = :spaceId and m.account.id = :accountId")
    Optional<SpaceMember> findMembership(UUID spaceId, UUID accountId);

    long countBySpaceId(UUID spaceId);

    long countBySpaceIdAndRole(UUID spaceId, SpaceRole role);

    @Modifying
    @Query("delete from SpaceMember m where m.space.id = :spaceId")
    void deleteBySpaceId(UUID spaceId);

    @Modifying
    @Query("delete from SpaceMember m where m.account.id = :accountId")
    void deleteByAccountId(UUID accountId);
}
