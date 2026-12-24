package stirling.software.accounts.spaces;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.util.FileSystemUtils;

import jakarta.servlet.http.Cookie;

import stirling.software.accounts.AccountsIntegrationTest;
import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountRole;
import stirling.software.accounts.core.SpaceFileRepository;
import stirling.software.accounts.core.SpaceMemberRepository;
import stirling.software.accounts.core.SpaceRepository;
import stirling.software.accounts.core.SpaceRole;

/** Starts every test with an administrator, an owner called olive, and empty storage. */
abstract class SpacesIntegrationTest extends AccountsIntegrationTest {

    static final String SPACES = "/api/v1/spaces";

    private static final Path STORAGE = newStorage();

    @Autowired SpaceRepository spaces;
    @Autowired SpaceMemberRepository members;
    @Autowired SpaceFileRepository files;

    Account admin;
    Account olive;
    MockHttpSession owner;

    private static Path newStorage() {
        try {
            Path folder = Files.createTempDirectory("spaces-test");
            folder.toFile().deleteOnExit();
            return folder;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("storage.local.basePath", STORAGE::toString);
    }

    @BeforeEach
    void createPeople() throws Exception {
        admin = createAccount("admin", AccountRole.ADMIN);
        olive = createAccount("olive", AccountRole.MEMBER);
        owner = signIn("olive");
    }

    @AfterEach
    void emptySpaces() throws IOException {
        files.deleteAll();
        members.deleteAll();
        spaces.deleteAll();
        FileSystemUtils.deleteRecursively(STORAGE.resolve("spaces"));
    }

    /** Creates a space owned by olive. */
    UUID createSpace(String name) throws Exception {
        return idOf(
                send(HttpMethod.POST, SPACES, owner, Map.of("name", name))
                        .andExpect(status().isCreated()));
    }

    UUID idOf(ResultActions result) throws Exception {
        return UUID.fromString(bodyOf(result).get("id").asString());
    }

    ResultActions addMember(UUID space, String username, SpaceRole role) throws Exception {
        return send(
                HttpMethod.POST,
                membersOf(space),
                owner,
                Map.of("username", username, "role", role));
    }

    /** Creates an account, adds it to olive's space and signs it in. */
    MockHttpSession join(UUID space, String username, SpaceRole role) throws Exception {
        createAccount(username, AccountRole.MEMBER);
        addMember(space, username, role).andExpect(status().isCreated());
        return signIn(username);
    }

    ResultActions upload(UUID space, MockHttpSession session, String name, String contents)
            throws Exception {
        MockMultipartFile file =
                new MockMultipartFile(
                        "file", name, "application/pdf", contents.getBytes(StandardCharsets.UTF_8));
        return mvc.perform(
                multipart(filesOf(space))
                        .file(file)
                        .session(session)
                        .cookie(new Cookie("XSRF-TOKEN", "token"))
                        .header("X-XSRF-TOKEN", "token"));
    }

    UUID uploaded(UUID space, String name) throws Exception {
        return idOf(upload(space, owner, name, "contents").andExpect(status().isCreated()));
    }

    static String spacePath(UUID space) {
        return SPACES + "/" + space;
    }

    static String membersOf(UUID space) {
        return spacePath(space) + "/members";
    }

    static String memberPath(UUID space, Account account) {
        return membersOf(space) + "/" + account.getId();
    }

    static String filesOf(UUID space) {
        return spacePath(space) + "/files";
    }

    static String filePath(UUID space, UUID file) {
        return filesOf(space) + "/" + file;
    }

    static Path folder(SpaceFileStore.Area area) {
        return STORAGE.resolve("spaces").resolve(area.name().toLowerCase(Locale.ROOT));
    }

    static List<String> stored(SpaceFileStore.Area area) throws IOException {
        if (!Files.exists(folder(area))) {
            return List.of();
        }
        try (Stream<Path> found = Files.list(folder(area))) {
            return found.map(file -> file.getFileName().toString()).toList();
        }
    }
}
