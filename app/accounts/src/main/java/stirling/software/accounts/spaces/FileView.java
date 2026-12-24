package stirling.software.accounts.spaces;

import java.time.Instant;
import java.util.UUID;

import stirling.software.accounts.core.SpaceFile;

/**
 * @param uploadedBy the uploader's username, kept after their account is deleted
 */
record FileView(UUID id, String name, long size, String uploadedBy, Instant uploadedAt) {

    static FileView of(SpaceFile file) {
        return new FileView(
                file.getId(),
                file.getDisplayName(),
                file.getSize(),
                file.getUploadedByName(),
                file.getUploadedAt());
    }
}
