package stirling.software.accounts.spaces;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Random;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContextHolder;

import stirling.software.accounts.AccountsTestApplication;
import stirling.software.accounts.core.AccountAuthentication;
import stirling.software.accounts.core.AccountPrincipal;
import stirling.software.accounts.core.SpaceFile;

/** Over a real connection, where the server's own multipart handling and limits apply. */
@SpringBootTest(
        classes = AccountsTestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "security.enableLogin=true",
            "spring.datasource.url=jdbc:h2:mem:accounts;DB_CLOSE_DELAY=-1",
            "spring.jpa.hibernate.ddl-auto=update",
            "spring.jpa.open-in-view=false",
            "spring.servlet.multipart.max-file-size=64MB",
            "spring.servlet.multipart.max-request-size=65MB"
        })
class SpaceTransferTest extends SpacesIntegrationTest {

    private static final String BOUNDARY = "----space-transfer";
    private static final long MEGABYTE = 1024 * 1024;

    @LocalServerPort private int port;
    @Autowired private SpaceFileService service;

    @Test
    void carriesALargeFileThereAndBack() throws Exception {
        UUID space = createSpace("Team");
        String key = createKey(owner);
        long size = 60 * MEGABYTE;
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> created =
                    client.send(upload(space, key, size), BodyHandlers.ofString());
            assertThat(created.statusCode()).isEqualTo(201);
            SpaceFile file = files.findAll().getFirst();
            assertThat(file.getSize()).isEqualTo(size);
            assertThat(file.getSha256()).isEqualTo(checksum(new Noise(size)));

            String path = filePath(space, file.getId());
            HttpResponse<InputStream> whole =
                    client.send(request(path, key).build(), BodyHandlers.ofInputStream());
            assertThat(whole.statusCode()).isEqualTo(200);
            assertThat(whole.headers().firstValueAsLong("Content-Length")).hasValue(size);
            assertThat(checksum(whole.body())).isEqualTo(file.getSha256());

            HttpResponse<byte[]> part =
                    client.send(
                            request(path, key).header("Range", "bytes=10-19").build(),
                            BodyHandlers.ofByteArray());
            assertThat(part.statusCode()).isEqualTo(206);
            assertThat(part.body()).isEqualTo(new Noise(20).readAllBytes(10));
        }
    }

    @Test
    void refusesAFileOverTheUploadLimit() throws Exception {
        UUID space = createSpace("Team");
        String key = createKey(owner);
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> response =
                    client.send(upload(space, key, 64 * MEGABYTE + 1), BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(413);
        }
        assertThat(files.count()).isZero();
        assertThat(stored(SpaceFileStore.Area.INCOMING)).isEmpty();
    }

    @Test
    void neverAsksForTheWholeUploadInMemory() throws Exception {
        UUID space = createSpace("Team");
        long size = 16 * MEGABYTE;
        MockMultipartFile upload =
                new MockMultipartFile("file", "big.bin", null, new byte[0]) {
                    @Override
                    public byte[] getBytes() {
                        throw new AssertionError("buffered");
                    }

                    @Override
                    public InputStream getInputStream() {
                        return new Noise(size);
                    }
                };
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new AccountAuthentication(AccountPrincipal.forSession(olive, false)));
        try {
            assertThat(service.upload(space, upload).size()).isEqualTo(size);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private HttpRequest.Builder request(String path, String key) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("X-API-KEY", key);
    }

    private HttpRequest upload(UUID space, String key, long size) {
        return request(filesOf(space), key)
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .POST(multipart(size))
                .build();
    }

    private static BodyPublisher multipart(long size) {
        String head =
                "--"
                        + BOUNDARY
                        + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"big.pdf\""
                        + "\r\nContent-Type: application/pdf\r\n\r\n";
        return BodyPublishers.concat(
                BodyPublishers.ofString(head),
                BodyPublishers.fromPublisher(
                        BodyPublishers.ofInputStream(() -> new Noise(size)), size),
                BodyPublishers.ofString("\r\n--" + BOUNDARY + "--\r\n"));
    }

    private static String checksum(InputStream source) throws Exception {
        try (DigestInputStream digesting =
                new DigestInputStream(source, MessageDigest.getInstance("SHA-256"))) {
            digesting.transferTo(OutputStream.nullOutputStream());
            return HexFormat.of().formatHex(digesting.getMessageDigest().digest());
        }
    }

    /** The same pseudo-random bytes every time, made as they are read. */
    private static final class Noise extends InputStream {

        private final Random random = new Random(7);
        private long remaining;

        private Noise(long size) {
            remaining = size;
        }

        @Override
        public int read() {
            return remaining-- > 0 ? random.nextInt(256) : -1;
        }

        @Override
        public int read(byte[] target, int offset, int length) {
            if (remaining <= 0) {
                return -1;
            }
            int count = (int) Math.min(length, remaining);
            for (int i = 0; i < count; i++) {
                target[offset + i] = (byte) read();
            }
            return count;
        }

        private byte[] readAllBytes(int skipped) throws IOException {
            skipNBytes(skipped);
            return readAllBytes();
        }
    }
}
