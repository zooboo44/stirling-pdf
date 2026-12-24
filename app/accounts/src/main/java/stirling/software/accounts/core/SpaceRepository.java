package stirling.software.accounts.core;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface SpaceRepository extends JpaRepository<Space, UUID> {

    /** Serialises changes to one space, such as removing its second-to-last owner. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Space s where s.id = :id")
    Optional<Space> lockById(UUID id);
}
