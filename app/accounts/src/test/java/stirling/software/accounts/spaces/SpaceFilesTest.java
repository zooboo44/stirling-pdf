package stirling.software.accounts.spaces;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.SpaceFile;
import stirling.software.accounts.core.SpaceRole;
import stirling.software.accounts.spaces.SpaceFileStore.Area;
import stirling.software.common.model.ApplicationProperties;

import tools.jackson.databind.JsonNode;

@Import(SpaceFilesTest.FailingCommit.class)
class SpaceFilesTest extends SpacesIntegrationTest {

    /** Makes the transaction that publishes the chosen action fail as it commits. */
    @TestConfiguration
    static class FailingCommit {

        private String action;

        @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
        void on(AccountEvent event) {
            if (event.action().equals(action)) {
                throw new IllegalStateException("refused by the test");
            }
        }
    }

    @Autowired private FailingCommit failingCommit;
    @Autowired private SpaceFileStore store;
    @Autowired private SpaceFileSweep sweep;
    @Autowired private TransactionTemplate transaction;
    @Autowired private ApplicationProperties properties;

    @AfterEach
    void reset() {
        failingCommit.action = null;
        properties.getStorage().setEnabled(true);
    }

    @Test
    void answersWithTheShapeTheWebAppReads() throws Exception {
        UUID space = createSpace("Team");

        JsonNode file =
                bodyOf(upload(space, owner, "a.pdf", "abc").andExpect(status().isCreated()));

        assertThat(file.propertyNames())
                .containsExactly("id", "name", "size", "uploadedBy", "uploadedAt");
        assertThat(file.get("name").asString()).isEqualTo("a.pdf");
        assertThat(file.get("size").asLong()).isEqualTo(3);
        assertThat(file.get("uploadedBy").asString()).isEqualTo("olive");
        JsonNode listed = bodyOf(read(filesOf(space), owner)).get(0);
        assertThat(listed.propertyNames()).isEqualTo(file.propertyNames());
        assertThat(listed.get("id")).isEqualTo(file.get("id"));
    }

    @Test
    void recordsTheChecksumAndUsesAGeneratedNameOnDisk() throws Exception {
        UUID space = createSpace("Team");

        upload(space, owner, "../../a.pdf", "abc").andExpect(status().isCreated());

        SpaceFile file = files.findAll().getFirst();
        assertThat(file.getSha256())
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(file.getContentType()).isEqualTo("application/pdf");
        assertThat(file.getStoredName()).isEqualTo(UUID.fromString(file.getStoredName()) + "");
        assertThat(stored(Area.FILES)).containsExactly(file.getStoredName());
        assertThat(stored(Area.INCOMING)).isEmpty();
        assertThat(folder(Area.FILES).resolve(file.getStoredName())).hasContent("abc");
    }

    @Test
    void sendsDownloadsAsPrivateAttachments() throws Exception {
        UUID space = createSpace("Team");

        read(filePath(space, uploaded(space, "page.html")), owner)
                .andExpect(status().isOk())
                .andExpect(content().string("contents"))
                .andExpect(content().contentType("application/octet-stream"))
                .andExpect(
                        header().string(
                                        "Content-Disposition",
                                        "attachment; filename=\"page.html\";"
                                                + " filename*=UTF-8''page.html"))
                .andExpect(header().stringValues("X-Content-Type-Options", "nosniff"))
                .andExpect(header().stringValues("Cache-Control", "no-store, private"));
    }

    @Test
    void keepsHostileNamesInsideTheHeader() throws Exception {
        UUID space = createSpace("Team");

        assertThat(dispositionOf(space, "a\r\nX-Injected: 1.pdf"))
                .startsWith("attachment; filename=\"aX-Injected: 1.pdf\";");
        assertThat(dispositionOf(space, "a\"; filename=\"b.exe"))
                .startsWith("attachment; filename=\"a\\\"; filename=\\\"b.exe\";");
        assertThat(dispositionOf(space, "C:\\temp\\r\u00e9sum\u00e9 \u65e5.pdf"))
                .endsWith("filename*=UTF-8''r%C3%A9sum%C3%A9%20%E6%97%A5.pdf");
    }

    private String dispositionOf(UUID space, String name) throws Exception {
        String value =
                read(filePath(space, uploaded(space, name)), owner)
                        .andExpect(status().isOk())
                        .andExpect(header().doesNotExist("X-Injected"))
                        .andReturn()
                        .getResponse()
                        .getHeader("Content-Disposition");
        assertThat(value).matches("[\\x20-\\x7e]+");
        return value;
    }

    @Test
    void leavesNothingBehindWhenTheUploadRollsBack() throws Exception {
        UUID space = createSpace("Team");
        failingCommit.action = SpaceEvents.FILE_UPLOADED;

        assertThatThrownBy(() -> upload(space, owner, "a.pdf", "abc"))
                .hasStackTraceContaining("refused by the test");

        assertThat(files.count()).isZero();
        assertThat(stored(Area.FILES)).isEmpty();
        assertThat(stored(Area.INCOMING)).isEmpty();
    }

    @Test
    void leavesNothingBehindWhenTheStreamBreaks() throws IOException {
        InputStream broken =
                new InputStream() {
                    @Override
                    public int read() throws IOException {
                        throw new IOException("connection lost");
                    }
                };

        assertThatThrownBy(
                        () ->
                                store.receive(
                                        new SequenceInputStream(
                                                new ByteArrayInputStream(new byte[100_000]),
                                                broken)))
                .isInstanceOf(IOException.class);

        assertThat(stored(Area.INCOMING)).isEmpty();
    }

    @Test
    void keepsTheContentsWhenADeleteRollsBack() throws Exception {
        UUID space = createSpace("Team");
        UUID file = uploaded(space, "a.pdf");

        failingCommit.action = SpaceEvents.FILE_DELETED;
        assertThatThrownBy(() -> send(HttpMethod.DELETE, filePath(space, file), owner, null))
                .hasStackTraceContaining("refused by the test");
        failingCommit.action = SpaceEvents.SPACE_DELETED;
        assertThatThrownBy(() -> send(HttpMethod.DELETE, spacePath(space), owner, null))
                .hasStackTraceContaining("refused by the test");
        read(filePath(space, file), owner).andExpect(content().string("contents"));

        failingCommit.action = null;
        send(HttpMethod.DELETE, filePath(space, file), owner, null)
                .andExpect(status().isNoContent());
        assertThat(stored(Area.FILES)).isEmpty();
    }

    @Test
    void removesTheContentsOfADeletedSpace() throws Exception {
        UUID space = createSpace("Team");
        uploaded(space, "a.pdf");
        uploaded(space, "b.pdf");
        join(space, "vera", SpaceRole.EDITOR);

        send(HttpMethod.DELETE, spacePath(space), owner, null).andExpect(status().isNoContent());

        assertThat(files.count()).isZero();
        assertThat(members.count()).isZero();
        assertThat(stored(Area.FILES)).isEmpty();
    }

    @Test
    void reportsContentsThatAreMissingFromDisk() throws Exception {
        UUID space = createSpace("Team");
        UUID file = uploaded(space, "a.pdf");
        Files.delete(folder(Area.FILES).resolve(stored(Area.FILES).getFirst()));

        read(filePath(space, file), owner)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("file_contents_missing"));
    }

    @Test
    void refusesUploadsWhileStorageIsTurnedOff() throws Exception {
        UUID space = createSpace("Team");
        properties.getStorage().setEnabled(false);

        upload(space, owner, "a.pdf", "abc")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("storage_disabled"));
    }

    @Test
    void sweepSetsOrphansAsideAndLaterDeletesThem() throws Exception {
        UUID space = createSpace("Team");
        uploaded(space, "a.pdf");
        String kept = stored(Area.FILES).getFirst();
        age(Area.FILES, kept, Duration.ofDays(400));
        String orphan = place(Area.FILES, Duration.ofHours(25));
        String recentOrphan = place(Area.FILES, Duration.ofHours(23));
        String abandoned = place(Area.INCOMING, Duration.ofHours(25));
        String slow = place(Area.INCOMING, Duration.ofHours(23));
        Path foreign = Files.writeString(folder(Area.FILES).resolve("notes.txt"), "mine");
        Files.setLastModifiedTime(foreign, FileTime.from(Instant.EPOCH));

        sweep.run();

        assertThat(stored(Area.FILES))
                .containsExactlyInAnyOrder(kept, recentOrphan, "notes.txt")
                .doesNotContain(orphan);
        assertThat(stored(Area.ORPHANED)).containsExactly(orphan);
        assertThat(stored(Area.INCOMING)).containsExactly(slow).doesNotContain(abandoned);

        age(Area.ORPHANED, orphan, Duration.ofDays(8));
        sweep.run();
        assertThat(stored(Area.ORPHANED)).isEmpty();
    }

    @Test
    void sweepReturnsAFileWhoseRecordComesBack() throws Exception {
        UUID space = createSpace("Team");
        UUID file = uploaded(space, "a.pdf");
        String name = stored(Area.FILES).getFirst();
        store.setAside(name, Instant.now().minus(Duration.ofDays(30)));
        assertThat(stored(Area.FILES)).isEmpty();

        sweep.run();

        read(filePath(space, file), owner).andExpect(content().string("contents"));
    }

    @Test
    void sweepLeavesAnUploadInProgressHoweverOldItLooks() throws Exception {
        try (SpaceFileStore.PendingFile pending =
                store.receive(new ByteArrayInputStream(new byte[] {1}))) {
            age(Area.INCOMING, pending.getStoredName(), Duration.ofDays(400));
            sweep.run();
            assertThat(stored(Area.INCOMING)).containsExactly(pending.getStoredName());

            pending.publish();
            age(Area.FILES, pending.getStoredName(), Duration.ofDays(400));
            sweep.run();
            assertThat(stored(Area.FILES)).containsExactly(pending.getStoredName());
        }
        assertThat(stored(Area.FILES)).isEmpty();
    }

    @Test
    void keepsAnUploadOnlyWhenItsTransactionDoesNotRollBack() throws Exception {
        try (SpaceFileStore.PendingFile pending =
                store.receive(new ByteArrayInputStream(new byte[] {1}))) {
            transaction.executeWithoutResult(
                    status -> {
                        AfterTransaction.unlessRolledBack(pending::keep);
                        status.setRollbackOnly();
                    });
        }
        assertThat(stored(Area.INCOMING)).isEmpty();
        try (SpaceFileStore.PendingFile pending =
                store.receive(new ByteArrayInputStream(new byte[] {1}))) {
            transaction.executeWithoutResult(
                    status -> AfterTransaction.unlessRolledBack(pending::keep));
        }
        assertThat(stored(Area.INCOMING)).hasSize(1);
    }

    private static String place(Area area, Duration age) throws IOException {
        String name = UUID.randomUUID().toString();
        Files.createDirectories(folder(area));
        Files.writeString(folder(area).resolve(name), "left behind");
        age(area, name, age);
        return name;
    }

    private static void age(Area area, String name, Duration age) throws IOException {
        Files.setLastModifiedTime(
                folder(area).resolve(name), FileTime.from(Instant.now().minus(age)));
    }
}
