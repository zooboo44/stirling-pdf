package stirling.software.accounts.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import jakarta.servlet.http.HttpServletResponse;

import stirling.software.accounts.AccountsTestApplication;
import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AuditRecord;
import stirling.software.accounts.core.AuditRecordRepository;

import tools.jackson.databind.ObjectMapper;

/** Asynchronous dispatches, error pages and startup events need a real server. */
@SpringBootTest(
        classes = AccountsTestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "security.enableLogin=true",
            "security.initialLogin.username=admin",
            "security.initialLogin.password=" + ToolRequestServerTest.PASSWORD,
            "spring.datasource.url=jdbc:h2:mem:audit-server;DB_CLOSE_DELAY=-1",
            "spring.jpa.hibernate.ddl-auto=update",
            "spring.jpa.open-in-view=false",
            "spring.mvc.async.request-timeout=1500ms"
        })
@Import(ToolRequestServerTest.Tools.class)
class ToolRequestServerTest {

    static final String PASSWORD = "correct horse battery";
    private static final int DELAY_MILLIS = 100;

    @Autowired private AuditRecordRepository records;
    @Autowired private ObjectMapper json;
    @LocalServerPort private int port;

    @RestController
    static class Tools {

        @PostMapping("/api/v1/misc/later")
        Callable<String> later() {
            return () -> {
                pause();
                return "done";
            };
        }

        @PostMapping("/api/v1/misc/at-once")
        Callable<String> atOnce() {
            return () -> "done";
        }

        @PostMapping("/api/v1/misc/stream")
        StreamingResponseBody stream() {
            return out -> {
                out.write("first".getBytes());
                out.flush();
                pause();
                out.write("last".getBytes());
            };
        }

        @PostMapping("/api/v1/misc/later-stream")
        Callable<ResponseEntity<StreamingResponseBody>> laterStream() {
            return () -> ResponseEntity.ok(stream());
        }

        @PostMapping("/api/v1/misc/broken-stream")
        StreamingResponseBody brokenStream() {
            return out -> {
                // More than the response buffer holds, so the status has been sent.
                out.write(new byte[1024 * 1024]);
                throw new IOException("disk full");
            };
        }

        @PostMapping("/api/v1/misc/long-stream")
        StreamingResponseBody longStream() {
            return out -> {
                for (int i = 0; i < 1_000; i++) {
                    out.write(new byte[1024 * 1024]);
                }
            };
        }

        @PostMapping("/api/v1/misc/never")
        DeferredResult<String> never() {
            return new DeferredResult<>();
        }

        @PostMapping("/api/v1/misc/throws")
        String fails() {
            throw new IllegalStateException("broken");
        }

        @PostMapping("/api/v1/misc/later-throws")
        Callable<String> failsLater() {
            return () -> {
                throw new IllegalStateException("broken");
            };
        }

        @PostMapping("/api/v1/misc/refuses")
        void refuses(HttpServletResponse response) throws IOException {
            response.sendError(422);
        }

        private static void pause() {
            try {
                Thread.sleep(DELAY_MILLIS);
            } catch (InterruptedException e) {
                throw new UncheckedIOException(new IOException(e));
            }
        }
    }

    @BeforeEach
    void forgetEarlierRequests() {
        records.deleteAll(toolRequests());
    }

    private List<AuditRecord> toolRequests() {
        return records.findAll().stream()
                .filter(entry -> entry.getAction().equals(ToolRequestFilter.TOOL_REQUEST))
                .toList();
    }

    private HttpResponse<String> call(String tool) throws Exception {
        try (HttpClient client = signedIn()) {
            return client.send(toolRequest(client, tool), HttpResponse.BodyHandlers.ofString());
        }
    }

    private HttpClient signedIn() throws Exception {
        HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        String credentials =
                json.writeValueAsString(Map.of("username", "admin", "password", PASSWORD));
        HttpRequest signIn = post(client, "/api/v1/accounts/session", credentials);
        assertThat(client.send(signIn, HttpResponse.BodyHandlers.discarding()).statusCode())
                .isEqualTo(200);
        return client;
    }

    private HttpRequest toolRequest(HttpClient client, String tool) throws Exception {
        return post(client, "/api/v1/misc/" + tool, "{}");
    }

    private String tokenFrom(HttpClient client) throws Exception {
        client.send(
                HttpRequest.newBuilder(uri("/api/v1/accounts/status")).build(),
                HttpResponse.BodyHandlers.discarding());
        return ((CookieManager) client.cookieHandler().orElseThrow())
                .getCookieStore().getCookies().stream()
                        .filter(cookie -> cookie.getName().equals("XSRF-TOKEN"))
                        .map(HttpCookie::getValue)
                        .findFirst()
                        .orElseThrow();
    }

    private HttpRequest post(HttpClient client, String path, String body) throws Exception {
        return HttpRequest.newBuilder(uri(path))
                .header("Content-Type", "application/json")
                .header("X-XSRF-TOKEN", tokenFrom(client))
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private AuditRecord recorded(String tool) throws InterruptedException {
        await().until(() -> !toolRequests().isEmpty());
        // A second record of the same request would follow closely.
        Thread.sleep(200);
        List<AuditRecord> found = toolRequests();
        assertThat(found)
                .extracting(AuditRecord::getActor, AuditRecord::getTarget)
                .containsExactly(tuple("admin", "/api/v1/misc/" + tool));
        return found.getFirst();
    }

    private void assertRecorded(
            String tool, int status, AccountEvent.Outcome outcome, long minMillis)
            throws InterruptedException {
        AuditRecord entry = recorded(tool);
        assertThat(entry.getOutcome()).isEqualTo(outcome);
        assertThat(json.readTree(entry.getDetails()).get("status").asInt()).isEqualTo(status);
        assertThat(json.readTree(entry.getDetails()).get("durationMs").asLong())
                .isGreaterThanOrEqualTo(minMillis);
    }

    @Test
    void recordsAnAsynchronousRequestWhenItCompletes() throws Exception {
        assertThat(call("later").body()).isEqualTo("done");
        assertRecorded("later", 200, AccountEvent.Outcome.SUCCESS, DELAY_MILLIS - 20);
    }

    @Test
    void finishesAnAsynchronousRequestMadeWithAnApiKey() throws Exception {
        try (HttpClient client = signedIn()) {
            HttpRequest create = post(client, "/api/v1/accounts/me/keys", "{\"label\":\"test\"}");
            String created = client.send(create, HttpResponse.BodyHandlers.ofString()).body();
            HttpRequest request =
                    HttpRequest.newBuilder(uri("/api/v1/misc/later"))
                            .header("X-API-KEY", json.readTree(created).get("key").asString())
                            .POST(HttpRequest.BodyPublishers.noBody())
                            .build();
            try (HttpClient script = HttpClient.newHttpClient()) {
                HttpResponse<String> answer =
                        script.send(request, HttpResponse.BodyHandlers.ofString());
                assertThat(answer.statusCode()).isEqualTo(200);
                assertThat(answer.body()).isEqualTo("done");
            }
        }
        assertRecorded("later", 200, AccountEvent.Outcome.SUCCESS, DELAY_MILLIS - 20);
    }

    @Test
    void recordsAsynchronousWorkThatEndsBeforeTheFilterReturns() throws Exception {
        assertThat(call("at-once").body()).isEqualTo("done");
        assertRecorded("at-once", 200, AccountEvent.Outcome.SUCCESS, 0);
    }

    @Test
    void timesAStreamToItsEnd() throws Exception {
        assertThat(call("stream").body()).isEqualTo("firstlast");
        assertRecorded("stream", 200, AccountEvent.Outcome.SUCCESS, DELAY_MILLIS - 20);
    }

    @Test
    void recordsARequestThatTurnsAsynchronousTwiceOnce() throws Exception {
        assertThat(call("later-stream").body()).isEqualTo("firstlast");
        assertRecorded("later-stream", 200, AccountEvent.Outcome.SUCCESS, DELAY_MILLIS - 20);
    }

    @Test
    void recordsAStreamThatBreaksAsAFailure() throws Exception {
        try {
            call("broken-stream");
        } catch (IOException e) {
            // The server may cut the connection.
        }
        assertRecorded("broken-stream", 200, AccountEvent.Outcome.FAILURE, 0);
    }

    @Test
    void recordsAStreamTheClientStopsReadingOnce() throws Exception {
        try (HttpClient client = signedIn()) {
            HttpResponse<InputStream> answer =
                    client.send(
                            toolRequest(client, "long-stream"),
                            HttpResponse.BodyHandlers.ofInputStream());
            answer.body().close();
        }
        recorded("long-stream");
    }

    @Test
    void recordsATimeout() throws Exception {
        assertThat(call("never").statusCode()).isEqualTo(503);
        assertRecorded("never", 503, AccountEvent.Outcome.FAILURE, 200);
    }

    @Test
    void recordsAnUnhandledException() throws Exception {
        assertThat(call("throws").statusCode()).isEqualTo(500);
        assertRecorded("throws", 500, AccountEvent.Outcome.FAILURE, 0);
    }

    @Test
    void recordsAnUnhandledExceptionInAsynchronousWork() throws Exception {
        assertThat(call("later-throws").statusCode()).isEqualTo(500);
        assertRecorded("later-throws", 500, AccountEvent.Outcome.FAILURE, 0);
    }

    @Test
    void recordsAnErrorSentByTheTool() throws Exception {
        assertThat(call("refuses").statusCode()).isEqualTo(422);
        assertRecorded("refuses", 422, AccountEvent.Outcome.FAILURE, 0);
    }

    @Test
    void recordsTheAccountCreatedAtStartup() {
        assertThat(records.findAll())
                .extracting(AuditRecord::getAction, AuditRecord::getActor, AuditRecord::getTarget)
                .contains(tuple(AccountEvent.ACCOUNT_CREATED, AccountEvent.SYSTEM, "admin"));
    }
}
