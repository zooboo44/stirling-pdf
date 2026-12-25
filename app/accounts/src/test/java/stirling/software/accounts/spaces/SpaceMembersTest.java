package stirling.software.accounts.spaces;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpSession;

import jakarta.persistence.EntityManagerFactory;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AccountRole;
import stirling.software.accounts.core.AccountService;
import stirling.software.accounts.core.SpaceMember;
import stirling.software.accounts.core.SpaceRole;

import tools.jackson.databind.JsonNode;

class SpaceMembersTest extends SpacesIntegrationTest {

    @Autowired private EntityManagerFactory entityManagerFactory;

    @Test
    void answersWithTheShapesTheWebAppReads() throws Exception {
        JsonNode created =
                bodyOf(
                        send(HttpMethod.POST, SPACES, owner, Map.of("name", " Team "))
                                .andExpect(status().isCreated()));
        UUID space = UUID.fromString(created.get("id").asString());
        assertThat(created.propertyNames())
                .containsExactly("id", "name", "role", "createdAt", "members");
        assertThat(created.get("name").asString()).isEqualTo("Team");
        assertThat(created.get("role").asString()).isEqualTo("OWNER");

        createAccount("Vera", AccountRole.MEMBER);
        JsonNode member =
                bodyOf(addMember(space, "vERA", SpaceRole.VIEWER).andExpect(status().isCreated()));
        assertThat(member.propertyNames())
                .containsExactly("accountId", "username", "displayName", "role");
        assertThat(member.get("username").asString()).isEqualTo("Vera");
        assertThat(member.get("displayName").isNull()).isTrue();
        assertThat(member.get("role").asString()).isEqualTo("VIEWER");

        JsonNode listed = bodyOf(read(SPACES, signIn("Vera")).andExpect(status().isOk()));
        assertThat(listed.isArray()).isTrue();
        assertThat(listed.get(0).get("role").asString()).isEqualTo("VIEWER");
        assertThat(listed.get(0).get("members"))
                .extracting(each -> each.get("username").asString())
                .containsExactly("olive", "Vera");
        assertThat(listed.get(0).get("members").get(1)).isEqualTo(member);

        JsonNode renamed =
                bodyOf(
                        send(HttpMethod.PATCH, spacePath(space), owner, Map.of("name", "Crew"))
                                .andExpect(status().isOk()));
        assertThat(renamed.propertyNames()).isEqualTo(created.propertyNames());
        assertThat(renamed.get("name").asString()).isEqualTo("Crew");
        assertThat(renamed.get("members")).hasSize(2);
    }

    @Test
    void listsAnyNumberOfSpacesWithTheSameNumberOfQueries() throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            createSpace("First");
            long queriesForOne = queriesToList(statistics, 1);
            for (int i = 0; i < 5; i++) {
                createSpace("Another " + i);
            }

            assertThat(queriesToList(statistics, 6)).isEqualTo(queriesForOne);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    // The count covers the whole application, and the audit log writes in the background, so the
    // lowest of a few reads is the one nothing else ran during.
    private long queriesToList(Statistics statistics, int spaces) throws Exception {
        long lowest = Long.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            statistics.clear();
            read(SPACES, owner).andExpect(jsonPath("$.length()").value(spaces));
            lowest = Math.min(lowest, statistics.getPrepareStatementCount());
        }
        return lowest;
    }

    @Test
    void refusesUnusableSpaceNames() throws Exception {
        for (String name : List.of("", "  ", "\u0000", "a".repeat(201))) {
            send(HttpMethod.POST, SPACES, owner, Map.of("name", name))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("space_name_invalid"));
        }
        send(HttpMethod.POST, SPACES, owner, Map.of())
                .andExpect(jsonPath("$.code").value("space_name_invalid"));
    }

    @Test
    void addsOnlyByAnExactUsernameOfAnEnabledAccount() throws Exception {
        UUID space = createSpace("Team");
        Account vera = createAccount("vera", AccountRole.MEMBER);
        accountService.update(vera.getId(), new AccountService.Changes(null, null, null, false));

        for (String name : List.of("ver", "vera", "nobody", "%", "")) {
            addMember(space, name, SpaceRole.VIEWER)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("account_unknown"));
        }
        send(HttpMethod.POST, membersOf(space), owner, Map.of("role", "VIEWER"))
                .andExpect(jsonPath("$.code").value("account_unknown"));
        send(HttpMethod.PUT, memberPath(space, vera), owner, Map.of("role", "VIEWER"))
                .andExpect(jsonPath("$.code").value("account_unknown"));

        accountService.update(vera.getId(), new AccountService.Changes(null, null, null, true));
        send(HttpMethod.POST, membersOf(space), owner, Map.of("username", "vera"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("space_role_required"));
        addMember(space, "vera", SpaceRole.VIEWER).andExpect(status().isCreated());
        addMember(space, "vera", SpaceRole.OWNER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("already_member"));
        assertThat(roleOf(space, vera)).isEqualTo(SpaceRole.VIEWER);
    }

    @Test
    void putAddsAMemberAndChangesARole() throws Exception {
        UUID space = createSpace("Team");
        Account vera = createAccount("vera", AccountRole.MEMBER);

        for (SpaceRole role : List.of(SpaceRole.VIEWER, SpaceRole.OWNER, SpaceRole.EDITOR)) {
            send(HttpMethod.PUT, memberPath(space, vera), owner, Map.of("role", role))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.accountId").value(vera.getId().toString()))
                    .andExpect(jsonPath("$.role").value(role.name()));
            assertThat(roleOf(space, vera)).isEqualTo(role);
        }
        send(HttpMethod.PUT, memberPath(space, vera), owner, new HashMap<>())
                .andExpect(status().isBadRequest());
    }

    @Test
    void letsAnyMemberLeaveExceptTheLastOwner() throws Exception {
        UUID space = createSpace("Team");
        MockHttpSession viewer = join(space, "vera", SpaceRole.VIEWER);
        Account vera = accounts.findByUsernameKey("vera").orElseThrow();

        send(HttpMethod.DELETE, memberPath(space, olive), owner, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("last_owner"));
        send(HttpMethod.PUT, memberPath(space, olive), owner, Map.of("role", "EDITOR"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("last_owner"));
        send(HttpMethod.DELETE, memberPath(space, vera), viewer, null)
                .andExpect(status().isNoContent());
        read(filesOf(space), viewer).andExpect(status().isNotFound());

        addMember(space, "vera", SpaceRole.OWNER).andExpect(status().isCreated());
        send(HttpMethod.DELETE, memberPath(space, olive), owner, null)
                .andExpect(status().isNoContent());
        assertThat(roleOf(space, vera)).isEqualTo(SpaceRole.OWNER);
    }

    @Test
    void keepsAnOwnerWhenTwoStepDownAtOnce() throws Exception {
        MockHttpSession other = null;
        for (int round = 0; round < 5; round++) {
            UUID space = createSpace("Team " + round);
            if (other == null) {
                other = join(space, "vera", SpaceRole.OWNER);
            } else {
                addMember(space, "vera", SpaceRole.OWNER).andExpect(status().isCreated());
            }
            Account vera = accounts.findByUsernameKey("vera").orElseThrow();
            CyclicBarrier start = new CyclicBarrier(2);
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                List<Future<Integer>> results =
                        pool.invokeAll(
                                List.of(
                                        stepDown(space, olive, owner, start),
                                        stepDown(space, vera, other, start)));
                assertThat(results).extracting(Future::get).containsExactlyInAnyOrder(200, 409);
            }
            assertThat(members.countBySpaceIdAndRole(space, SpaceRole.OWNER)).isEqualTo(1);
        }
    }

    private Callable<Integer> stepDown(
            UUID space, Account account, MockHttpSession session, CyclicBarrier start) {
        return () -> {
            start.await();
            return send(
                            HttpMethod.PUT,
                            memberPath(space, account),
                            session,
                            Map.of("role", "VIEWER"))
                    .andReturn()
                    .getResponse()
                    .getStatus();
        };
    }

    @Test
    void handsASpaceToTheMostSeniorMemberWhenItsOnlyOwnerIsDeleted() throws Exception {
        UUID space = createSpace("Team");
        UUID file = uploaded(space, "a.pdf");
        join(space, "first-viewer", SpaceRole.VIEWER);
        join(space, "disabled-editor", SpaceRole.EDITOR);
        MockHttpSession heir = join(space, "first-editor", SpaceRole.EDITOR);
        join(space, "second-editor", SpaceRole.EDITOR);
        accountService.update(
                accounts.findByUsernameKey("disabled-editor").orElseThrow().getId(),
                new AccountService.Changes(null, null, null, false));

        accountService.delete(olive.getId());

        assertThat(members.findWithAccountBySpaceId(space))
                .filteredOn(member -> member.getRole() == SpaceRole.OWNER)
                .extracting(member -> member.getAccount().getUsername())
                .containsExactly("first-editor");
        read(filePath(space, file), heir).andExpect(status().isOk());
        AccountEvent event = events.last(SpaceEvents.MEMBER_ROLE_CHANGED);
        assertThat(event.target()).isEqualTo("first-editor");
        assertThat(event.details()).containsEntry("reason", "owner_account_deleted");
    }

    @Test
    void leavesRolesAloneWhenAnotherOwnerRemains() throws Exception {
        UUID space = createSpace("Team");
        join(space, "vera", SpaceRole.OWNER);
        join(space, "ed", SpaceRole.EDITOR);

        accountService.delete(olive.getId());

        assertThat(members.findWithAccountBySpaceId(space))
                .extracting(SpaceMember::getRole)
                .containsExactlyInAnyOrder(SpaceRole.OWNER, SpaceRole.EDITOR);
    }

    @Test
    void deletesASpaceNobodyIsLeftIn() throws Exception {
        UUID space = createSpace("Alone");
        uploaded(space, "a.pdf");

        accountService.delete(olive.getId());

        assertThat(spaces.existsById(space)).isFalse();
        assertThat(files.count()).isZero();
        assertThat(stored(SpaceFileStore.Area.FILES)).isEmpty();
        assertThat(events.last(SpaceEvents.SPACE_DELETED).target()).isEqualTo("Alone");
    }

    @Test
    void publishesEveryChange() throws Exception {
        UUID space = createSpace("Team");
        assertEvent(SpaceEvents.SPACE_CREATED, "Team", space);
        Account vera = createAccount("vera", AccountRole.MEMBER);
        addMember(space, "vera", SpaceRole.VIEWER);
        assertEvent(SpaceEvents.MEMBER_ADDED, "vera", space);
        send(HttpMethod.PUT, memberPath(space, vera), owner, Map.of("role", "EDITOR"));
        assertEvent(SpaceEvents.MEMBER_ROLE_CHANGED, "vera", space);
        send(HttpMethod.DELETE, memberPath(space, vera), owner, null);
        assertEvent(SpaceEvents.MEMBER_REMOVED, "vera", space);
        UUID file = uploaded(space, "a.pdf");
        assertEvent(SpaceEvents.FILE_UPLOADED, file.toString(), space);
        send(HttpMethod.DELETE, filePath(space, file), owner, null);
        assertEvent(SpaceEvents.FILE_DELETED, file.toString(), space);
        send(HttpMethod.PATCH, spacePath(space), owner, Map.of("name", "Crew"));
        assertEvent(SpaceEvents.SPACE_RENAMED, "Crew", space);
        send(HttpMethod.DELETE, spacePath(space), owner, null);
        assertEvent(SpaceEvents.SPACE_DELETED, "Crew", space);
    }

    private void assertEvent(String action, String target, UUID space) {
        AccountEvent event = events.last(action);
        assertThat(event.actor()).isEqualTo("olive");
        assertThat(event.target()).isEqualTo(target);
        assertThat(event.details()).containsEntry("spaceId", space.toString());
    }

    private SpaceRole roleOf(UUID space, Account account) {
        return members.findMembership(space, account.getId()).orElseThrow().getRole();
    }
}
