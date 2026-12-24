package stirling.software.accounts.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import stirling.software.accounts.AccountsIntegrationTest;

class AccountServiceTest extends AccountsIntegrationTest {

    @Autowired private ExternalIdentityRepository identities;
    @Autowired private SpaceRepository spaces;
    @Autowired private SpaceMemberRepository spaceMembers;
    @Autowired private SpaceFileRepository spaceFiles;
    @Autowired private AuditRecordRepository auditRecords;

    @Test
    void refusesANameThatDiffersOnlyInCase() {
        createAccount("Sam", AccountRole.ADMIN);

        assertProblem("username_taken", () -> createAccount("sAM", AccountRole.MEMBER));
    }

    @Test
    void acceptsPasswordsFromTwelveTo128Characters() {
        assertProblem("password_length", () -> create("a".repeat(11)));
        assertProblem("password_length", () -> create("a".repeat(129)));
        // 128 four-byte characters: far over the 72 bytes bcrypt allows.
        assertThat(create("\uD83D\uDD11".repeat(128)).getPasswordHash()).startsWith("{pbkdf2");
    }

    @Test
    void neverRemovesTheLastEnabledAdministrator() {
        UUID admin = createAccount("admin", AccountRole.ADMIN).getId();
        UUID other = createAccount("other", AccountRole.ADMIN).getId();
        accountService.update(other, new AccountService.Changes(null, null, null, false));

        assertProblem(
                "last_admin",
                () ->
                        accountService.update(
                                admin,
                                new AccountService.Changes(null, null, AccountRole.MEMBER, null)));
        assertProblem(
                "last_admin",
                () ->
                        accountService.update(
                                admin, new AccountService.Changes(null, null, null, false)));
        assertProblem("last_admin", () -> accountService.delete(admin));

        accountService.update(other, new AccountService.Changes(null, null, null, true));
        accountService.delete(admin);
        assertThat(accounts.findById(admin)).isEmpty();
    }

    @Test
    void keepsAnAdministratorWhenTwoDemoteEachOtherAtOnce() throws Exception {
        for (int round = 0; round < 5; round++) {
            accounts.deleteAll();
            UUID first = createAccount("first", AccountRole.ADMIN).getId();
            UUID second = createAccount("second", AccountRole.ADMIN).getId();
            CyclicBarrier start = new CyclicBarrier(2);
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                List<Future<Boolean>> results =
                        pool.invokeAll(List.of(demote(first, start), demote(second, start)));
                assertThat(results).extracting(Future::get).containsExactlyInAnyOrder(true, false);
            }
            assertThat(accountService.list()).filteredOn(Account::isActiveAdmin).hasSize(1);
        }
    }

    private Callable<Boolean> demote(UUID id, CyclicBarrier start) {
        return () -> {
            start.await();
            try {
                accountService.update(
                        id, new AccountService.Changes(null, null, AccountRole.MEMBER, null));
                return true;
            } catch (AccountProblem e) {
                return false;
            }
        };
    }

    @Test
    void matchesExternalIdentitiesByProviderAndSubjectOnly() {
        assertProblem(
                "setup_required",
                () -> accountService.createExternal("sam", null, null, "acme", "subject-1"));
        createAccount("admin", AccountRole.ADMIN);

        Account sam =
                accountService.createExternal("sam", null, "sam@example.com", "acme", "subject-1");

        assertThat(accountService.findByIdentity("acme", "subject-1"))
                .map(Account::getId)
                .contains(sam.getId());
        assertThat(accountService.findByIdentity("other", "subject-1")).isEmpty();
        assertProblem(
                "identity_taken",
                () -> accountService.linkIdentity(sam.getId(), "acme", "subject-1"));
        accountService.unlinkIdentity(
                sam.getId(), accountService.identitiesOf(sam.getId()).getFirst().getId());
        assertThat(accountService.findByIdentity("acme", "subject-1")).isEmpty();
    }

    @Test
    void deletesWhatBelongsToTheAccountAndKeepsWhatBelongsToASpace() {
        Account admin = createAccount("admin", AccountRole.ADMIN);
        Account sam = createAccount("sam", AccountRole.MEMBER);
        accountService.linkIdentity(sam.getId(), "acme", "subject-1");
        Space space = spaces.save(new Space("Team", null, sam.getCreatedAt()));
        spaceMembers.save(new SpaceMember(space, sam, SpaceRole.OWNER, sam.getCreatedAt()));
        spaceMembers.save(new SpaceMember(space, admin, SpaceRole.VIEWER, sam.getCreatedAt()));
        SpaceFile file =
                spaceFiles.save(
                        new SpaceFile(
                                space,
                                "a.pdf",
                                UUID.randomUUID().toString(),
                                "application/pdf",
                                3,
                                "0".repeat(64),
                                sam,
                                sam.getCreatedAt()));
        assertThat(spaceMembers.findMembership(space.getId(), sam.getId())).isPresent();
        assertThat(spaceMembers.findWithSpaceByAccountId(sam.getId())).hasSize(1);

        accountService.delete(sam.getId());

        assertThat(identities.findAll()).isEmpty();
        assertThat(spaceMembers.findWithAccountBySpaceId(space.getId()))
                .extracting(member -> member.getAccount().getUsername())
                .containsExactly("admin");
        assertThat(spaceFiles.findByIdAndSpaceId(file.getId(), space.getId()))
                .map(SpaceFile::getUploadedByName)
                .contains("sam");
        spaceFiles.deleteAll();
        spaceMembers.deleteAll();
        spaces.deleteAll();
    }

    @Test
    void storesAuditRecords() {
        AuditRecord saved =
                auditRecords.save(
                        new AuditRecord(
                                Instant.now(),
                                "sam",
                                AccountEvent.SIGN_IN,
                                null,
                                AccountEvent.Outcome.SUCCESS,
                                "::1",
                                "{\"method\":\"password\"}"));

        assertThat(auditRecords.findById(saved.getId()))
                .map(AuditRecord::getDetails)
                .contains("{\"method\":\"password\"}");
        auditRecords.deleteAll();
    }

    private Account create(String password) {
        return accountService.create(
                new AccountService.NewAccount(
                        "sam", password, null, null, AccountRole.ADMIN, false));
    }

    private static void assertProblem(String code, ThrowingCallable action) {
        assertThatExceptionOfType(AccountProblem.class)
                .isThrownBy(action)
                .extracting(AccountProblem::getCode)
                .isEqualTo(code);
    }
}
