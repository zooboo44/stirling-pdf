package stirling.software.accounts.spaces;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.AccountRemovalListener;
import stirling.software.accounts.core.AccountRepository;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.core.CurrentAccount;
import stirling.software.accounts.core.Space;
import stirling.software.accounts.core.SpaceMember;
import stirling.software.accounts.core.SpaceMemberRepository;
import stirling.software.accounts.core.SpaceRepository;
import stirling.software.accounts.core.SpaceRole;
import stirling.software.accounts.core.Usernames;

/** Keeps at least one owner in every space, also when an owner's account is deleted. */
@Service
@ConditionalOnLogin
@RequiredArgsConstructor
@Transactional
class SpaceMemberService implements AccountRemovalListener {

    // An owner who cannot sign in could not look after the space, so enabled accounts come first.
    private static final Comparator<MemberRow> BY_SENIORITY =
            Comparator.comparing(MemberRow::enabled)
                    .thenComparing(MemberRow::role)
                    .reversed()
                    .thenComparing(MemberRow::addedAt)
                    .thenComparing(MemberRow::accountId);

    private final CurrentAccount currentAccount;
    private final SpaceAccess access;
    private final SpaceService spaceService;
    private final SpaceQueries queries;
    private final AccountRepository accounts;
    private final SpaceRepository spaces;
    private final SpaceMemberRepository members;
    private final SpaceEvents events;
    private final Clock clock;

    /**
     * @param username matched as at sign-in: the whole name, in any case
     */
    public MemberView add(UUID spaceId, String username, SpaceRole role) {
        access.require(spaceId, SpaceRole.OWNER);
        requireRole(role);
        UUID accountId =
                accounts.findByUsernameKey(Usernames.key(username))
                        .map(Account::getId)
                        .orElseThrow(SpaceMemberService::accountUnknown);
        Account account = lockAccount(accountId);
        Space space = access.lock(spaceId, SpaceRole.OWNER);
        if (queries.findRole(spaceId, accountId).isPresent()) {
            throw new AccountProblem(
                    HttpStatus.CONFLICT,
                    "already_member",
                    "That person is already a member of this space.");
        }
        return add(space, account, role);
    }

    /** Changes a member's role, or adds the account if it is not a member yet. */
    public MemberView setRole(UUID spaceId, UUID accountId, SpaceRole role) {
        access.require(spaceId, SpaceRole.OWNER);
        requireRole(role);
        Account account = lockAccount(accountId);
        Space space = access.lock(spaceId, SpaceRole.OWNER);
        Optional<SpaceMember> existing = members.findMembership(spaceId, accountId);
        if (existing.isEmpty()) {
            return add(space, account, role);
        }
        SpaceMember member = existing.get();
        if (member.getRole() != role) {
            requireAnotherOwner(member);
            member.setRole(role);
            events.publish(
                    SpaceEvents.MEMBER_ROLE_CHANGED,
                    account.getUsername(),
                    space,
                    Map.of("role", role.name()));
        }
        return MemberView.of(account, role);
    }

    /** Owners can remove anyone, and every member can remove themselves. */
    public void remove(UUID spaceId, UUID accountId) {
        boolean leaving = accountId.equals(currentAccount.requireId());
        Space space = access.lock(spaceId, leaving ? SpaceRole.VIEWER : SpaceRole.OWNER);
        SpaceMember member =
                members.findMembership(spaceId, accountId).orElseThrow(AccountProblem::notFound);
        requireAnotherOwner(member);
        members.delete(member);
        events.publish(
                SpaceEvents.MEMBER_REMOVED,
                member.getAccount().getUsername(),
                space,
                Map.of("role", member.getRole().name()));
    }

    /**
     * Hands each space the account alone owns to its most senior remaining member, and deletes the
     * spaces that would have no members left.
     */
    @Override
    public void beforeRemoval(Account account) {
        for (UUID spaceId : queries.findSpaceIdsOf(account.getId())) {
            spaces.lockById(spaceId).ifPresent(space -> settle(space, account.getId()));
        }
    }

    private void settle(Space space, UUID leavingId) {
        List<MemberRow> remaining =
                queries.findMembers(space.getId()).stream()
                        .filter(member -> !member.accountId().equals(leavingId))
                        .toList();
        if (remaining.isEmpty()) {
            spaceService.deleteLocked(space);
        } else if (remaining.stream().noneMatch(member -> member.role() == SpaceRole.OWNER)) {
            MemberRow heir = remaining.stream().min(BY_SENIORITY).orElseThrow();
            members.findMembership(space.getId(), heir.accountId())
                    .orElseThrow()
                    .setRole(SpaceRole.OWNER);
            events.publish(
                    SpaceEvents.MEMBER_ROLE_CHANGED,
                    heir.username(),
                    space,
                    Map.of("role", SpaceRole.OWNER.name(), "reason", "owner_account_deleted"));
        }
    }

    private MemberView add(Space space, Account account, SpaceRole role) {
        // Same answer as for no account: owners are not told who is disabled.
        if (!account.isEnabled()) {
            throw accountUnknown();
        }
        members.save(new SpaceMember(space, account, role, clock.instant()));
        events.publish(
                SpaceEvents.MEMBER_ADDED,
                account.getUsername(),
                space,
                Map.of("role", role.name()));
        return MemberView.of(account, role);
    }

    /** Held so that the account cannot be deleted while it is being given a membership. */
    private Account lockAccount(UUID accountId) {
        return accounts.lockById(accountId).orElseThrow(SpaceMemberService::accountUnknown);
    }

    /** The caller holds the lock on the space, so two owners cannot step down at once. */
    private void requireAnotherOwner(SpaceMember member) {
        if (member.getRole() == SpaceRole.OWNER
                && members.countBySpaceIdAndRole(member.getSpace().getId(), SpaceRole.OWNER) == 1) {
            throw new AccountProblem(
                    HttpStatus.CONFLICT,
                    "last_owner",
                    "A space needs an owner. Make someone else an owner first, or delete the"
                            + " space.");
        }
    }

    private static void requireRole(SpaceRole role) {
        if (role == null) {
            throw new AccountProblem(
                    HttpStatus.BAD_REQUEST, "space_role_required", "Choose a role.");
        }
    }

    private static AccountProblem accountUnknown() {
        return new AccountProblem(
                HttpStatus.NOT_FOUND, "account_unknown", "There is no account with that name.");
    }
}
