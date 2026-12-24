package stirling.software.accounts.core;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SpaceFileRepository extends JpaRepository<SpaceFile, UUID> {

    List<SpaceFile> findBySpaceIdOrderByUploadedAtDesc(UUID spaceId);

    /** Matching the space too stops a member of one space from reading another's file by id. */
    Optional<SpaceFile> findByIdAndSpaceId(UUID id, UUID spaceId);

    long countBySpaceId(UUID spaceId);

    @Modifying
    @Query("delete from SpaceFile f where f.space.id = :spaceId")
    void deleteBySpaceId(UUID spaceId);
}
