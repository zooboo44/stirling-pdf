package stirling.software.accounts.spaces;

import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.common.model.ApplicationProperties;

/**
 * The contents of space files, in {@code spaces} under {@code storage.local.basePath}. Every name
 * on disk is a UUID made here. Knows nothing of the database: {@link SpaceFileService} keeps the
 * two together and {@link SpaceFileSweep} repairs what a crash leaves behind.
 */
@Slf4j
@Component
@ConditionalOnLogin
class SpaceFileStore {

    enum Area {
        /** Uploads still being written. */
        INCOMING,
        /** Complete files. */
        FILES,
        /** Files no record refers to, kept for a while in case the database was the wrong one. */
        ORPHANED;

        private String folder() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static final Pattern STORED_NAME =
            Pattern.compile("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}");

    private final Path root;

    /** Names whose upload this server has not finished; the sweep leaves them alone. */
    private final Set<String> unsettled = ConcurrentHashMap.newKeySet();

    SpaceFileStore(ApplicationProperties properties) {
        root =
                Path.of(properties.getStorage().getLocal().getBasePath())
                        .toAbsolutePath()
                        .normalize()
                        .resolve("spaces");
    }

    /**
     * Writes the stream to a temporary file. The caller closes the result, which removes the file
     * again unless it was kept.
     */
    PendingFile receive(InputStream source) throws IOException {
        String name = UUID.randomUUID().toString();
        unsettled.add(name);
        boolean received = false;
        try {
            Path target = path(Area.INCOMING, name);
            Files.createDirectories(target.getParent());
            DigestInputStream digesting = new DigestInputStream(source, sha256());
            long size;
            try (FileChannel channel =
                    FileChannel.open(
                            target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                size = digesting.transferTo(Channels.newOutputStream(channel));
                // The record must not outlive the contents if the power fails after the commit.
                channel.force(true);
            }
            String checksum = HexFormat.of().formatHex(digesting.getMessageDigest().digest());
            received = true;
            return new PendingFile(name, size, checksum);
        } finally {
            if (!received) {
                delete(Area.INCOMING, name);
                unsettled.remove(name);
            }
        }
    }

    Resource open(String storedName) {
        return new FileSystemResource(path(Area.FILES, storedName));
    }

    /** Never fails; the sweep retries what could not be removed. */
    void delete(String storedName) {
        delete(Area.FILES, storedName);
    }

    void delete(Area area, String storedName) {
        try {
            Files.deleteIfExists(path(area, storedName));
        } catch (IOException e) {
            log.warn("Could not delete space file {}: {}", storedName, e.toString());
        }
    }

    /**
     * Names in the area last written before the given time, leaving out uploads in progress and
     * anything this class did not create. The caller closes the stream.
     */
    Stream<String> settledBefore(Area area, Instant before) throws IOException {
        Path folder = root.resolve(area.folder());
        if (!Files.isDirectory(folder)) {
            return Stream.empty();
        }
        return Files.list(folder)
                .filter(file -> STORED_NAME.matcher(file.getFileName().toString()).matches())
                .filter(file -> !unsettled.contains(file.getFileName().toString()))
                .filter(file -> isFileFromBefore(file, before))
                .map(file -> file.getFileName().toString());
    }

    void setAside(String storedName, Instant now) {
        try {
            // Its age in the new place counts from now.
            Files.setLastModifiedTime(path(Area.FILES, storedName), FileTime.from(now));
        } catch (IOException e) {
            log.warn("Could not set aside space file {}: {}", storedName, e.toString());
            return;
        }
        move(storedName, Area.FILES, Area.ORPHANED);
    }

    void restore(String storedName) {
        move(storedName, Area.ORPHANED, Area.FILES);
    }

    private void move(String storedName, Area from, Area to) {
        try {
            moveInto(storedName, from, to);
        } catch (IOException e) {
            log.warn("Could not move space file {}: {}", storedName, e.toString());
        }
    }

    private void moveInto(String storedName, Area from, Area to) throws IOException {
        Path target = path(to, storedName);
        Files.createDirectories(target.getParent());
        Files.move(path(from, storedName), target, StandardCopyOption.ATOMIC_MOVE);
    }

    private Path path(Area area, String storedName) {
        if (!STORED_NAME.matcher(storedName).matches()) {
            throw new IllegalArgumentException("Not a stored file name");
        }
        return root.resolve(area.folder()).resolve(storedName);
    }

    private static boolean isFileFromBefore(Path file, Instant before) {
        try {
            return Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                    && Files.getLastModifiedTime(file).toInstant().isBefore(before);
        } catch (NoSuchFileException e) {
            return false;
        } catch (IOException e) {
            log.warn("Could not inspect {}: {}", file.getFileName(), e.toString());
            return false;
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** An upload on disk that no record refers to yet. */
    @Getter(AccessLevel.PACKAGE)
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    final class PendingFile implements AutoCloseable {

        private final String storedName;
        private final long size;
        private final String sha256;

        @Getter(AccessLevel.NONE)
        private boolean kept;

        void publish() throws IOException {
            moveInto(storedName, Area.INCOMING, Area.FILES);
        }

        void keep() {
            kept = true;
        }

        @Override
        public void close() {
            if (!kept) {
                delete(Area.INCOMING, storedName);
                delete(Area.FILES, storedName);
            }
            unsettled.remove(storedName);
        }
    }
}
