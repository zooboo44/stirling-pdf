package stirling.software.accounts.spaces;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpSession;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountRole;
import stirling.software.accounts.core.SpaceRole;

import tools.jackson.databind.JsonNode;

class SpaceAccessTest extends SpacesIntegrationTest {

    private enum Caller {
        OUTSIDER,
        ADMINISTRATOR,
        VIEWER,
        EDITOR,
        OWNER;

        private int expect(SpaceRole required, int success) {
            if (this == OUTSIDER || this == ADMINISTRATOR) {
                return 404;
            }
            return SpaceRole.valueOf(name()).includes(required) ? success : 403;
        }
    }

    @ParameterizedTest
    @EnumSource
    void allowsEachRoleItsOwnEndpoints(Caller caller) throws Exception {
        UUID space = createSpace("Team");
        UUID file = uploaded(space, "a.pdf");
        Account target = createAccount("target", AccountRole.MEMBER);
        createAccount("newcomer", AccountRole.MEMBER);
        addMember(space, "target", SpaceRole.VIEWER);
        MockHttpSession session =
                switch (caller) {
                    case ADMINISTRATOR -> signIn("admin");
                    case OUTSIDER -> {
                        createAccount("outsider", AccountRole.MEMBER);
                        yield signIn("outsider");
                    }
                    default -> join(space, "caller", SpaceRole.valueOf(caller.name()));
                };

        read(filesOf(space), session).andExpect(status().is(caller.expect(SpaceRole.VIEWER, 200)));
        read(filePath(space, file), session)
                .andExpect(status().is(caller.expect(SpaceRole.VIEWER, 200)));
        upload(space, session, "b.pdf", "b")
                .andExpect(status().is(caller.expect(SpaceRole.EDITOR, 201)));
        send(HttpMethod.DELETE, filePath(space, file), session, null)
                .andExpect(status().is(caller.expect(SpaceRole.EDITOR, 204)));
        send(HttpMethod.PATCH, spacePath(space), session, Map.of("name", "New"))
                .andExpect(status().is(caller.expect(SpaceRole.OWNER, 200)));
        send(
                        HttpMethod.POST,
                        membersOf(space),
                        session,
                        Map.of("username", "newcomer", "role", "VIEWER"))
                .andExpect(status().is(caller.expect(SpaceRole.OWNER, 201)));
        send(HttpMethod.PUT, memberPath(space, target), session, Map.of("role", "EDITOR"))
                .andExpect(status().is(caller.expect(SpaceRole.OWNER, 200)));
        send(HttpMethod.DELETE, memberPath(space, target), session, null)
                .andExpect(status().is(caller.expect(SpaceRole.OWNER, 204)));
        send(HttpMethod.DELETE, spacePath(space), session, null)
                .andExpect(status().is(caller.expect(SpaceRole.OWNER, 204)));

        assertThat(spaces.existsById(space)).isEqualTo(caller != Caller.OWNER);
    }

    @Test
    void answersANonMemberAsIfTheSpaceDidNotExist() throws Exception {
        UUID space = createSpace("Team");
        MockHttpSession session = signIn("admin");

        JsonNode existing = bodyOf(read(filesOf(space), session));
        JsonNode missing = bodyOf(read(filesOf(UUID.randomUUID()), session));

        assertThat(existing).isEqualTo(missing);
        assertThat(existing.get("code").asString()).isEqualTo("not_found");
        read(SPACES, session).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void doesNotFindAFileThroughAnotherSpace() throws Exception {
        UUID file = uploaded(createSpace("First"), "a.pdf");
        UUID second = createSpace("Second");

        read(filePath(second, file), owner).andExpect(status().isNotFound());
        send(HttpMethod.DELETE, filePath(second, file), owner, null)
                .andExpect(status().isNotFound());
        assertThat(files.existsById(file)).isTrue();
    }

    @Test
    void needsASignInAndACsrfToken() throws Exception {
        UUID space = createSpace("Team");

        read(SPACES, null).andExpect(status().isUnauthorized());
        read(filesOf(space), null).andExpect(status().isUnauthorized());
        mvc.perform(delete(spacePath(space)).session(owner)).andExpect(status().isForbidden());
    }

    @Test
    void acceptsAnApiKey() throws Exception {
        createSpace("Team");

        mvc.perform(get(SPACES).header("X-API-KEY", createKey(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }
}
