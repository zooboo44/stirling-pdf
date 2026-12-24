package stirling.software.accounts.spaces;

import java.time.Instant;
import java.util.UUID;

import stirling.software.accounts.core.SpaceRole;

/** A space as one of its members sees it; the role is that member's. */
record SpaceRow(UUID id, String name, SpaceRole role, Instant createdAt) {}
