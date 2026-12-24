package stirling.software.accounts.spaces;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.AccountRepository;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.core.CurrentAccount;
import stirling.software.accounts.core.Space;
import stirling.software.accounts.core.SpaceFileRepository;
import stirling.software.accounts.core.SpaceMember;
import stirling.software.accounts.core.SpaceMemberRepository;
import stirling.software.accounts.core.SpaceRepository;
import stirling.software.accounts.core.SpaceRole;

@Service
@ConditionalOnLogin
@RequiredArgsConstructor
@Transactional
class SpaceService {

    private final CurrentAccount currentAccount;
    private final SpaceAccess access;
    private final SpaceQueries queries;
    private final AccountRepository accounts;
    private final SpaceRepository spaces;
    private final SpaceMemberRepository members;
    private final SpaceFileRepository files;
    private final SpaceFileStore store;
    private final SpaceEvents events;
    private final Clock clock;

    /** The spaces the current account belongs to. */
    @Transactional(readOnly = true)
    public List<SpaceView> list() {
        UUID accountId = currentAccount.requireId();
        Map<UUID, List<MemberRow>> membersBySpace =
                queries.findMembersAround(accountId).stream()
                        .collect(Collectors.groupingBy(MemberRow::spaceId));
        return queries.findSpacesOf(accountId).stream()
                .map(
                        space ->
                                SpaceView.of(
                                        space, membersBySpace.getOrDefault(space.id(), List.of())))
                .toList();
    }

    public SpaceView create(String name) {
        String cleanName = DisplayText.spaceName(name);
        // Locked so that a deletion of this account running now sees the space it would leave.
        Account owner =
                accounts.lockById(currentAccount.requireId()).orElseThrow(AccountProblem::notFound);
        Instant now = clock.instant();
        Space space = spaces.save(new Space(cleanName, null, now));
        members.save(new SpaceMember(space, owner, SpaceRole.OWNER, now));
        events.publish(SpaceEvents.SPACE_CREATED, cleanName, space, Map.of());
        return view(space.getId());
    }

    public SpaceView rename(UUID spaceId, String name) {
        Space space = access.lock(spaceId, SpaceRole.OWNER);
        String cleanName = DisplayText.spaceName(name);
        String previousName = space.getName();
        if (!cleanName.equals(previousName)) {
            space.setName(cleanName);
            events.publish(
                    SpaceEvents.SPACE_RENAMED,
                    cleanName,
                    space,
                    Map.of("previousName", previousName));
        }
        return view(spaceId);
    }

    public void delete(UUID spaceId) {
        deleteLocked(access.lock(spaceId, SpaceRole.OWNER));
    }

    /**
     * Deletes the space with its files and memberships, without checking access. The caller holds
     * the lock on the space.
     */
    void deleteLocked(Space space) {
        UUID spaceId = space.getId();
        List<String> storedNames = queries.findStoredNames(spaceId);
        files.deleteBySpaceId(spaceId);
        members.deleteBySpaceId(spaceId);
        queries.deleteSpace(spaceId);
        events.publish(
                SpaceEvents.SPACE_DELETED,
                space.getName(),
                space,
                Map.of("files", storedNames.size()));
        AfterTransaction.committed(() -> storedNames.forEach(store::delete));
    }

    private SpaceView view(UUID spaceId) {
        SpaceRow space =
                queries.findSpace(spaceId, currentAccount.requireId())
                        .orElseThrow(AccountProblem::notFound);
        return SpaceView.of(space, queries.findMembers(spaceId));
    }
}
