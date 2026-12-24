package stirling.software.accounts.spaces;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import stirling.software.accounts.core.SpaceRole;

/**
 * @param role the caller's own role
 */
record SpaceView(
        UUID id, String name, SpaceRole role, Instant createdAt, List<MemberView> members) {

    static SpaceView of(SpaceRow space, List<MemberRow> members) {
        return new SpaceView(
                space.id(),
                space.name(),
                space.role(),
                space.createdAt(),
                members.stream().map(MemberView::of).toList());
    }
}
