package stirling.software.accounts.spaces;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.core.CurrentAccount;
import stirling.software.accounts.core.Space;
import stirling.software.accounts.core.SpaceRepository;
import stirling.software.accounts.core.SpaceRole;

/** Decides what the current account may do in a space. Being an administrator gives no access. */
@Component
@ConditionalOnLogin
@RequiredArgsConstructor
class SpaceAccess {

    private final CurrentAccount currentAccount;
    private final SpaceRepository spaces;
    private final SpaceQueries queries;

    /**
     * @throws AccountProblem 404 for a non-member, as for a space that does not exist; 403 for a
     *     member whose role is too low
     */
    void require(UUID spaceId, SpaceRole required) {
        SpaceRole role =
                queries.findRole(spaceId, currentAccount.requireId())
                        .orElseThrow(AccountProblem::notFound);
        if (!role.includes(required)) {
            throw new AccountProblem(
                    HttpStatus.FORBIDDEN,
                    "space_role_too_low",
                    "Your role in this space does not allow this.");
        }
    }

    /**
     * Locks the space until the transaction ends, then checks access, so the answer stays true
     * while the caller makes its change. A caller that also locks an account must do that first:
     * deleting an account locks the account, then its spaces.
     *
     * @throws AccountProblem as {@link #require}
     */
    Space lock(UUID spaceId, SpaceRole required) {
        Space space = spaces.lockById(spaceId).orElseThrow(AccountProblem::notFound);
        require(spaceId, required);
        return space;
    }
}
