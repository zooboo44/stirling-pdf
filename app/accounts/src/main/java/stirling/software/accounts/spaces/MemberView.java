package stirling.software.accounts.spaces;

import java.util.UUID;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.SpaceRole;

/** What members of a space may know about each other; leaves out the email address. */
record MemberView(UUID accountId, String username, String displayName, SpaceRole role) {

    static MemberView of(MemberRow member) {
        return new MemberView(
                member.accountId(), member.username(), member.displayName(), member.role());
    }

    static MemberView of(Account account, SpaceRole role) {
        return new MemberView(
                account.getId(), account.getUsername(), account.getDisplayName(), role);
    }
}
