package stirling.software.accounts.spaces;

import java.time.Instant;
import java.util.UUID;

import stirling.software.accounts.core.SpaceRole;

record MemberRow(
        UUID spaceId,
        UUID accountId,
        String username,
        String displayName,
        boolean enabled,
        SpaceRole role,
        Instant addedAt) {}
