package stirling.software.accounts.spaces;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.AccountEvents;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.core.Space;

/** Publishes changes to spaces; the details always say which space. */
@Component
@ConditionalOnLogin
@RequiredArgsConstructor
class SpaceEvents {

    static final String SPACE_CREATED = "space.created";
    static final String SPACE_RENAMED = "space.renamed";
    static final String SPACE_DELETED = "space.deleted";
    static final String MEMBER_ADDED = "space.member_added";
    static final String MEMBER_ROLE_CHANGED = "space.member_role_changed";
    static final String MEMBER_REMOVED = "space.member_removed";
    static final String FILE_UPLOADED = "space.file_uploaded";
    static final String FILE_DELETED = "space.file_deleted";

    private final AccountEvents events;

    void publish(String action, String target, Space space, Map<String, Object> extra) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("spaceId", space.getId().toString());
        details.put("space", space.getName());
        details.putAll(extra);
        events.succeeded(action, target, details);
    }
}
