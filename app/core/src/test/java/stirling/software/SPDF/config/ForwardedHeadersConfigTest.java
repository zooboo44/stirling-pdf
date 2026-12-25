package stirling.software.SPDF.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.eclipse.jetty.io.Content;
import org.eclipse.jetty.server.Handler;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.Response;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.util.Callback;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import stirling.software.common.model.ApplicationProperties;

class ForwardedHeadersConfigTest {

    @Test
    void believesATrustedProxy() throws Exception {
        assertThat(
                        answer(
                                List.of(),
                                "X-Forwarded-For: 203.0.113.9",
                                "X-Forwarded-Proto: https",
                                "X-Forwarded-Host: pdf.example.com"))
                .isEqualTo("203.0.113.9 https://pdf.example.com/ 203.0.113.9");
    }

    @Test
    void ignoresAnyoneElse() throws Exception {
        for (String proxies : List.of("none", "192.0.2.1", "not an address")) {
            assertThat(
                            answer(
                                    List.of(proxies),
                                    "X-Forwarded-For: 203.0.113.9",
                                    "Forwarded: for=203.0.113.9;proto=https",
                                    "X-Forwarded-Host: evil.example"))
                    .isEqualTo("127.0.0.1 http://localhost/ 203.0.113.9");
        }
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "6.6.6.6, 203.0.113.9 | 203.0.113.9",
                "6.6.6.6, 203.0.113.9, 10.0.0.2 | 203.0.113.9",
                "10.0.0.3, 10.0.0.2 | 10.0.0.3",
                "nonsense, 203.0.113.9:4711 | 203.0.113.9",
                "nonsense, 10.0.0.2 | 10.0.0.2",
                "nonsense | 127.0.0.1",
                "[2001:db8::7]:443 | 2001:db8:0:0:0:0:0:7"
            })
    void takesTheAddressThatTheLastTrustedProxySaw(String chain, String client) throws Exception {
        assertThat(answer(List.of(), "X-Forwarded-For: " + chain, "Forwarded: for=9.9.9.9"))
                .startsWith(client + " ");
    }

    @Test
    void stillShowsTheApplicationWhatWasReceived() throws Exception {
        assertThat(answer(List.of(), "X-Forwarded-For: nonsense")).endsWith(" nonsense");
        assertThat(answer(List.of(), "X-Forwarded-For: 6.6.6.6, 203.0.113.9"))
                .startsWith("203.0.113.9 ")
                .endsWith(" 6.6.6.6, 203.0.113.9");
    }

    @Test
    void readsOnlyTheLastElementOfForwarded() throws Exception {
        assertThat(answer(List.of(), "Forwarded: for=6.6.6.6, for=203.0.113.9"))
                .startsWith("203.0.113.9 ");
    }

    @ParameterizedTest
    @CsvSource({
        "10.1.2.0/23, 10.1.3.255, true",
        "10.1.2.0/23, 10.1.4.0, false",
        "10.1.2.3, 10.1.2.3, true",
        "10.1.2.3, 10.1.2.4, false",
        "fd00::/9, fd7f::1, true",
        "fd00::/9, 10.0.0.1, false",
        "0.0.0.0/0, 8.8.8.8, true",
        "10.0.0.0/99, 10.0.0.0, false"
    })
    void matchesRanges(String range, String address, boolean expected) {
        assertThat(new TrustedProxies(List.of(range)).contains(InetAddress.ofLiteral(address)))
                .isEqualTo(expected);
    }

    private static String answer(List<String> proxies, String... headers) throws Exception {
        ApplicationProperties properties = new ApplicationProperties();
        properties.getSecurity().setTrustedProxies(proxies);
        Server server = new Server();
        ServerConnector connector = new ServerConnector(server);
        connector.setHost("127.0.0.1");
        server.addConnector(connector);
        server.setHandler(
                new Handler.Abstract() {
                    @Override
                    public boolean handle(Request request, Response response, Callback callback) {
                        Content.Sink.write(
                                response,
                                true,
                                strip(Request.getRemoteAddr(request))
                                        + " "
                                        + request.getHttpURI().getScheme()
                                        + "://"
                                        + Request.getServerName(request)
                                        + "/ "
                                        + request.getHeaders().get("X-Forwarded-For"),
                                callback);
                        return true;
                    }
                });
        new ForwardedHeadersConfig()
                .forwardedHeadersFromTrustedProxies(properties)
                .customize(server);
        server.start();
        try (Socket socket = new Socket("127.0.0.1", connector.getLocalPort())) {
            String request =
                    "GET / HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n"
                            + String.join("\r\n", headers)
                            + "\r\n\r\n";
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            String answer =
                    new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return answer.lines()
                    .filter(line -> line.contains("://"))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError(answer));
        } finally {
            server.stop();
        }
    }

    private static String strip(String address) {
        return address.replaceAll("[\\[\\]]", "");
    }
}
