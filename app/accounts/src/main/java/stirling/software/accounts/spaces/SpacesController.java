package stirling.software.accounts.spaces;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.core.SpaceRole;

@RestController
@ConditionalOnLogin
@RequestMapping("/api/v1/spaces")
@RequiredArgsConstructor
class SpacesController {

    private final SpaceService spaces;
    private final SpaceMemberService members;

    record SpaceName(String name) {}

    record NewMember(String username, SpaceRole role) {}

    record MemberRole(SpaceRole role) {}

    @GetMapping
    List<SpaceView> list() {
        return spaces.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    SpaceView create(@RequestBody SpaceName request) {
        return spaces.create(request.name());
    }

    @PatchMapping("/{id}")
    SpaceView rename(@PathVariable UUID id, @RequestBody SpaceName request) {
        return spaces.rename(id, request.name());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        spaces.delete(id);
    }

    @PostMapping("/{id}/members")
    @ResponseStatus(HttpStatus.CREATED)
    MemberView addMember(@PathVariable UUID id, @RequestBody NewMember request) {
        return members.add(id, request.username(), request.role());
    }

    @PutMapping("/{id}/members/{accountId}")
    MemberView setMemberRole(
            @PathVariable UUID id, @PathVariable UUID accountId, @RequestBody MemberRole request) {
        return members.setRole(id, accountId, request.role());
    }

    @DeleteMapping("/{id}/members/{accountId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeMember(@PathVariable UUID id, @PathVariable UUID accountId) {
        members.remove(id, accountId);
    }
}
