package stirling.software.accounts.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.zaxxer.hikari.HikariDataSource;

import stirling.software.accounts.AccountsTestApplication;

/**
 * The pool replaces every connection within half an hour. H2 evaluates a check constraint on the
 * connection that created the table, so one check anywhere makes its table read-only from then on.
 */
@SpringBootTest(
        classes = AccountsTestApplication.class,
        properties = {
            "security.enableLogin=true",
            "spring.jpa.hibernate.ddl-auto=update",
            "spring.jpa.open-in-view=false"
        })
@DirtiesContext
class ConnectionTurnoverTest {

    private static final String PASSWORD = "correct horse battery";

    @TempDir static Path folder;

    @Autowired private HikariDataSource pool;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AccountService accounts;
    @Autowired private AuditRecordRepository auditRecords;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.datasource.url",
                () -> "jdbc:h2:file:" + folder.resolve("accounts") + ";DB_CLOSE_DELAY=-1");
    }

    @BeforeEach
    void replaceTheConnectionsThatCreatedTheTables() {
        pool.getHikariPoolMXBean().softEvictConnections();
    }

    @Test
    void keepsAcceptingChanges() {
        Account account = accounts.create(newAccount("sam"));

        accounts.update(
                account.getId(), new AccountService.Changes("Sam", null, AccountRole.ADMIN, null));
        auditRecords.saveAndFlush(
                new AuditRecord(
                        Instant.now(),
                        "sam",
                        "test.done",
                        null,
                        AccountEvent.Outcome.SUCCESS,
                        null,
                        null));

        assertThat(accounts.get(account.getId()).getRole()).isEqualTo(AccountRole.ADMIN);
    }

    @Test
    void createsNoCheckConstraints() {
        assertThat(
                        jdbc.queryForList(
                                "select constraint_name, check_clause"
                                        + " from information_schema.check_constraints"))
                .isEmpty();
    }

    @Test
    void reportsATakenNameOnlyWhenItIsTaken() {
        accounts.create(newAccount("kim"));
        assertThatThrownBy(() -> accounts.create(newAccount("KIM")))
                .isInstanceOf(AccountProblem.class)
                .extracting("code")
                .isEqualTo("username_taken");

        jdbc.execute("alter table accounts add constraint broken check (username <> 'lee')");
        try {
            assertThatThrownBy(() -> accounts.create(newAccount("lee")))
                    .isNotInstanceOf(AccountProblem.class);
        } finally {
            jdbc.execute("alter table accounts drop constraint broken");
        }
    }

    private static AccountService.NewAccount newAccount(String username) {
        return new AccountService.NewAccount(
                username, PASSWORD, null, null, AccountRole.MEMBER, false);
    }
}
