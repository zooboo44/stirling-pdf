package stirling.software.accounts.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AccountRole;
import stirling.software.accounts.core.AuditRecord;
import stirling.software.common.model.ApplicationProperties;

import tools.jackson.databind.JsonNode;

class AuditQueryTest extends AuditTestSupport {

    private static final String AUDIT = "/api/v1/accounts/audit";
    private static final String CSV = AUDIT + ".csv";
    private static final Instant NOON = Instant.parse("2026-03-01T12:00:00Z");

    @Autowired private AuditRetention retention;
    @Autowired private ApplicationProperties properties;

    private MockHttpSession admin;

    @BeforeEach
    void signInAsAdministrator() throws Exception {
        createAccount("admin", AccountRole.ADMIN);
        admin = signIn("admin");
        stored();
        records.deleteAll();
    }

    @AfterEach
    void restoreRetention() {
        properties.getSecurity().setAuditRetentionDays(90);
    }

    private static AuditRecord entry(Instant at, String actor, String action, String target) {
        return new AuditRecord(
                at, actor, action, target, AccountEvent.Outcome.SUCCESS, "10.0.0.1", null);
    }

    private ResultActions query(String path, String... parameters) throws Exception {
        MockHttpServletRequestBuilder request = get(path).session(admin);
        for (int i = 0; i < parameters.length; i += 2) {
            request.param(parameters[i], parameters[i + 1]);
        }
        return mvc.perform(request);
    }

    private List<String> targets(String... parameters) throws Exception {
        JsonNode body = bodyOf(query(AUDIT, parameters).andExpect(status().isOk()));
        return body.get("items").valueStream().map(item -> item.get("target").asString()).toList();
    }

    // The web app is written against exactly this.
    @Test
    void answersInTheShapeTheWebAppReads() throws Exception {
        AuditRecord withDetails =
                records.save(
                        new AuditRecord(
                                NOON,
                                "admin",
                                "account.updated",
                                "sam",
                                AccountEvent.Outcome.FAILURE,
                                "10.0.0.1",
                                "{\"changed\":[\"role\"],\"role\":\"ADMIN\"}"));
        AuditRecord bare =
                records.save(
                        new AuditRecord(
                                NOON.minusSeconds(1),
                                "system",
                                "account.created",
                                null,
                                AccountEvent.Outcome.SUCCESS,
                                null,
                                null));

        JsonNode body = bodyOf(query(AUDIT, "size", "10").andExpect(status().isOk()));

        assertThat(body)
                .isEqualTo(
                        json.readTree(
                                """
                                {
                                  "items": [
                                    {
                                      "id": "%s",
                                      "at": "2026-03-01T12:00:00Z",
                                      "actor": "admin",
                                      "action": "account.updated",
                                      "target": "sam",
                                      "outcome": "FAILURE",
                                      "clientIp": "10.0.0.1",
                                      "details": {"changed": ["role"], "role": "ADMIN"}
                                    },
                                    {
                                      "id": "%s",
                                      "at": "2026-03-01T11:59:59Z",
                                      "actor": "system",
                                      "action": "account.created",
                                      "target": null,
                                      "outcome": "SUCCESS",
                                      "clientIp": null,
                                      "details": {}
                                    }
                                  ],
                                  "page": 0,
                                  "size": 10,
                                  "total": 2
                                }
                                """
                                        .formatted(withDetails.getId(), bare.getId())));
    }

    @Test
    void filtersByTimeActorAndAction() throws Exception {
        records.save(entry(NOON, "Sam", "key.created", "noon"));
        records.save(entry(NOON.plusSeconds(60), "sam", "key.revoked", "later"));
        records.save(entry(NOON.minusSeconds(60), "kim", "key.created", "earlier"));

        assertThat(targets()).containsExactly("later", "noon", "earlier");
        assertThat(targets("from", NOON.toString())).containsExactly("later", "noon");
        assertThat(targets("to", NOON.toString())).containsExactly("earlier");
        assertThat(targets("from", "2026-03-01T13:00:00+01:00", "to", "2026-03-01T12:01:00Z"))
                .containsExactly("noon");
        assertThat(targets("actor", " SAM ")).containsExactly("later", "noon");
        assertThat(targets("action", "key.created")).containsExactly("noon", "earlier");
        assertThat(targets("actor", "sam", "action", "key.created")).containsExactly("noon");
        assertThat(targets("actor", "", "action", " ", "from", "", "to", "")).hasSize(3);
        assertThat(targets("actor", "sa%")).isEmpty();
        assertThat(targets("actor", "' or '1'='1")).isEmpty();
    }

    @Test
    void pagesThroughRecordsOfTheSameMomentWithoutRepeating() throws Exception {
        records.saveAll(
                IntStream.range(0, 25)
                        .mapToObj(i -> entry(NOON, "sam", "tool.request", "t" + i))
                        .toList());

        List<String> seen = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            seen.addAll(targets("size", "10", "page", String.valueOf(page)));
        }

        assertThat(seen).hasSize(25).doesNotHaveDuplicates();
        query(AUDIT, "size", "10", "page", "3")
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.page").value(3))
                .andExpect(jsonPath("$.total").value(25));
    }

    @Test
    void capsThePageSize() throws Exception {
        query(AUDIT, "size", "100000")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(AuditController.MAX_PAGE_SIZE));
        query(AUDIT, "page", "", "size", "").andExpect(jsonPath("$.size").value(50));
    }

    @ParameterizedTest
    @CsvSource({
        "page, -1",
        "page, x",
        "page, 2147483647",
        "page, 99999999999",
        "size, 0",
        "size, -5",
        "size, 1.5",
        "from, yesterday",
        "from, 2026-03-01",
        "to, 2026-13-01T00:00:00Z"
    })
    void refusesInvalidParameters(String name, String value) throws Exception {
        query(AUDIT, name, value)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_filter"));
    }

    @Test
    void refusesAReversedRange() throws Exception {
        for (String path : List.of(AUDIT, CSV)) {
            query(path, "from", NOON.plusSeconds(1).toString(), "to", NOON.toString())
                    .andExpect(status().isBadRequest())
                    .andExpect(header().doesNotExist("Content-Disposition"))
                    .andExpect(jsonPath("$.code").value("invalid_filter"));
        }
    }

    @Test
    void exportsSafeCells() throws Exception {
        AuditRecord saved =
                records.save(
                        new AuditRecord(
                                NOON,
                                "sam",
                                "space.created",
                                " =cmd|'/c calc'!A1, \"x\"",
                                AccountEvent.Outcome.SUCCESS,
                                null,
                                "{\"name\":\"Zo\u00EB\"}"));

        String text =
                query(CSV)
                        .andExpect(status().isOk())
                        .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                        .andExpect(
                                header().string(
                                                "Content-Disposition",
                                                "attachment; filename=\"audit.csv\""))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        assertThat(text)
                .isEqualTo(
                        "\"id\",\"at\",\"actor\",\"action\",\"target\",\"outcome\",\"clientIp\",\"details\"\r\n"
                                + "\""
                                + saved.getId()
                                + "\",\"2026-03-01T12:00:00Z\",\"sam\",\"space.created\","
                                + "\"' =cmd|'/c calc'!A1, \"\"x\"\"\",\"SUCCESS\",\"\","
                                + "\"{\"\"name\"\":\"\"Zo\u00EB\"\"}\"\r\n");
    }

    @Test
    void exportsEveryMatchAcrossBatches() throws Exception {
        int matches = 2 * AuditController.EXPORT_BATCH_SIZE + 7;
        List<AuditRecord> entries = new ArrayList<>();
        for (int i = 0; i < matches; i++) {
            // Batches end in the middle of a run of equal times.
            entries.add(entry(NOON.plusSeconds(i / 300), "sam", "tool.request", "t" + i));
        }
        entries.add(entry(NOON, "kim", "tool.request", "other"));
        records.saveAll(entries);

        List<String> rows =
                query(CSV, "actor", "sam")
                        .andReturn()
                        .getResponse()
                        .getContentAsString()
                        .lines()
                        .skip(1)
                        .toList();

        assertThat(rows)
                .hasSize(matches)
                .doesNotHaveDuplicates()
                .noneMatch(row -> row.contains("kim"));
        assertThat(rows.stream().map(row -> row.split(",")[1]))
                .isSortedAccordingTo(Comparator.reverseOrder());
    }

    @Test
    void deletesExpiredRecords() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        records.save(entry(now.minus(Duration.ofDays(91)), "sam", "a.b", "expired"));
        records.save(entry(now.minus(Duration.ofDays(89)), "sam", "a.b", "recent"));

        properties.getSecurity().setAuditRetentionDays(0);
        retention.deleteExpired();
        assertThat(records.count()).isEqualTo(2);

        properties.getSecurity().setAuditRetentionDays(90);
        retention.deleteExpired();
        assertThat(records.findAll()).extracting(AuditRecord::getTarget).containsExactly("recent");
    }

    @Test
    void keepsRecordsNinetyDaysByDefault() {
        assertThat(new ApplicationProperties().getSecurity().getAuditRetentionDays()).isEqualTo(90);
    }
}
