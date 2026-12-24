package stirling.software.accounts.spaces;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.core.CurrentAccount;
import stirling.software.accounts.core.Space;
import stirling.software.accounts.core.SpaceFile;
import stirling.software.accounts.core.SpaceFileRepository;
import stirling.software.accounts.core.SpaceRole;
import stirling.software.common.model.ApplicationProperties;

@Slf4j
@Service
@ConditionalOnLogin
@RequiredArgsConstructor
class SpaceFileService {

    private final CurrentAccount currentAccount;
    private final SpaceAccess access;
    private final SpaceFileRepository files;
    private final SpaceFileStore store;
    private final SpaceEvents events;
    private final TransactionTemplate transaction;
    private final ApplicationProperties properties;
    private final Clock clock;

    record Download(String name, Resource contents) {}

    @Transactional(readOnly = true)
    public List<FileView> list(UUID spaceId) {
        access.require(spaceId, SpaceRole.VIEWER);
        return files.findBySpaceIdOrderByUploadedAtDesc(spaceId).stream()
                .map(FileView::of)
                .toList();
    }

    /**
     * Not transactional as a whole: a slow copy would hold a database connection. Access is
     * therefore checked before the copy, to refuse early, and again when the file is recorded.
     */
    public FileView upload(UUID spaceId, MultipartFile upload) throws IOException {
        access.require(spaceId, SpaceRole.EDITOR);
        if (!properties.getStorage().isEnabled()) {
            throw new AccountProblem(
                    HttpStatus.FORBIDDEN,
                    "storage_disabled",
                    "Storing files is turned off on this server.");
        }
        try (InputStream contents = upload.getInputStream();
                SpaceFileStore.PendingFile pending = store.receive(contents)) {
            return transaction.execute(status -> record(spaceId, upload, pending));
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    private FileView record(
            UUID spaceId, MultipartFile upload, SpaceFileStore.PendingFile pending) {
        // With an unknown outcome the record may exist, so the file stays for the sweep to judge.
        AfterTransaction.unlessRolledBack(pending::keep);
        Space space = access.lock(spaceId, SpaceRole.EDITOR);
        try {
            pending.publish();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        SpaceFile file =
                files.saveAndFlush(
                        new SpaceFile(
                                space,
                                DisplayText.fileName(upload.getOriginalFilename()),
                                pending.getStoredName(),
                                DisplayText.contentType(upload.getContentType()),
                                pending.getSize(),
                                pending.getSha256(),
                                currentAccount.require(),
                                clock.instant()));
        publish(SpaceEvents.FILE_UPLOADED, file, space);
        return FileView.of(file);
    }

    @Transactional(readOnly = true)
    public Download download(UUID spaceId, UUID fileId) {
        access.require(spaceId, SpaceRole.VIEWER);
        SpaceFile file = find(spaceId, fileId);
        Resource contents = store.open(file.getStoredName());
        if (!contents.exists()) {
            log.error("Space file {} is missing on disk as {}", fileId, file.getStoredName());
            throw new AccountProblem(
                    HttpStatus.NOT_FOUND,
                    "file_contents_missing",
                    "The contents of this file are no longer on the server.");
        }
        return new Download(file.getDisplayName(), contents);
    }

    @Transactional
    public void delete(UUID spaceId, UUID fileId) {
        Space space = access.lock(spaceId, SpaceRole.EDITOR);
        SpaceFile file = find(spaceId, fileId);
        files.delete(file);
        publish(SpaceEvents.FILE_DELETED, file, space);
        AfterTransaction.committed(() -> store.delete(file.getStoredName()));
    }

    private SpaceFile find(UUID spaceId, UUID fileId) {
        return files.findByIdAndSpaceId(fileId, spaceId).orElseThrow(AccountProblem::notFound);
    }

    private void publish(String action, SpaceFile file, Space space) {
        events.publish(
                action,
                file.getDisplayName(),
                space,
                Map.of("fileId", file.getId().toString(), "size", file.getSize()));
    }
}
