package stirling.software.accounts.spaces;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import stirling.software.accounts.core.Space;
import stirling.software.accounts.core.SpaceRole;

/**
 * Reads that return values, not entities. An entity loaded before a lock is taken keeps its old
 * state when it is queried again in the same transaction, so a check repeated after the lock would
 * see the role from before it.
 */
interface SpaceQueries extends Repository<Space, UUID> {

    @Query(
            "select m.role from SpaceMember m"
                    + " where m.space.id = :spaceId and m.account.id = :accountId")
    Optional<SpaceRole> findRole(UUID spaceId, UUID accountId);

    @Query(
            "select new stirling.software.accounts.spaces.SpaceRow("
                    + "s.id, s.name, m.role, s.createdAt)"
                    + " from SpaceMember m join m.space s"
                    + " where m.account.id = :accountId order by lower(s.name), s.id")
    List<SpaceRow> findSpacesOf(UUID accountId);

    @Query(
            "select new stirling.software.accounts.spaces.SpaceRow("
                    + "s.id, s.name, m.role, s.createdAt)"
                    + " from SpaceMember m join m.space s"
                    + " where s.id = :spaceId and m.account.id = :accountId")
    Optional<SpaceRow> findSpace(UUID spaceId, UUID accountId);

    /** The members of every space the account belongs to. */
    @Query(
            "select new stirling.software.accounts.spaces.MemberRow("
                    + "m.space.id, a.id, a.username, a.displayName, a.enabled, m.role, m.addedAt)"
                    + " from SpaceMember m join m.account a"
                    + " where m.space.id in"
                    + " (select mine.space.id from SpaceMember mine"
                    + " where mine.account.id = :accountId)"
                    + " order by a.usernameKey")
    List<MemberRow> findMembersAround(UUID accountId);

    @Query(
            "select new stirling.software.accounts.spaces.MemberRow("
                    + "m.space.id, a.id, a.username, a.displayName, a.enabled, m.role, m.addedAt)"
                    + " from SpaceMember m join m.account a"
                    + " where m.space.id = :spaceId order by a.usernameKey")
    List<MemberRow> findMembers(UUID spaceId);

    /** Ordered so that concurrent callers lock the spaces in the same order. */
    @Query(
            "select m.space.id from SpaceMember m"
                    + " where m.account.id = :accountId order by m.space.id")
    List<UUID> findSpaceIdsOf(UUID accountId);

    @Query("select f.storedName from SpaceFile f where f.space.id = :spaceId")
    List<String> findStoredNames(UUID spaceId);

    /** Those of the given names that a file record still refers to. */
    @Query("select f.storedName from SpaceFile f where f.storedName in :names")
    List<String> findReferenced(Collection<String> names);

    @Modifying
    @Query("delete from Space s where s.id = :spaceId")
    void deleteSpace(UUID spaceId);
}
