package stirling.software.SPDF.config;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.jetty.http.HttpFields;
import org.eclipse.jetty.http.HttpHeader;
import org.eclipse.jetty.server.ForwardedRequestCustomizer;
import org.eclipse.jetty.server.HttpConfiguration;
import org.eclipse.jetty.server.Request;
import org.springframework.boot.jetty.JettyServerCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import lombok.extern.slf4j.Slf4j;

import stirling.software.common.model.ApplicationProperties;

/**
 * Applies the headers in which a reverse proxy describes the original request, but only when a
 * trusted proxy sent them. Jetty alone believes anyone, and takes the first address in {@code
 * X-Forwarded-For}, which is the one the client may have made up.
 */
@Slf4j
@Configuration
public class ForwardedHeadersConfig {

    @Bean
    public JettyServerCustomizer forwardedHeadersFromTrustedProxies(
            ApplicationProperties properties) {
        Customizer customizer =
                new Customizer(new TrustedProxies(properties.getSecurity().getTrustedProxies()));
        return server ->
                List.of(server.getConnectors()).stream()
                        .flatMap(connector -> connector.getConnectionFactories().stream())
                        .filter(HttpConfiguration.ConnectionFactory.class::isInstance)
                        .map(HttpConfiguration.ConnectionFactory.class::cast)
                        .map(HttpConfiguration.ConnectionFactory::getHttpConfiguration)
                        .distinct()
                        .forEach(configuration -> configuration.addCustomizer(customizer));
    }

    static final class Customizer implements HttpConfiguration.Customizer {

        private final TrustedProxies trusted;
        private final ForwardedRequestCustomizer jetty = new ForwardedRequestCustomizer();
        private final AtomicBoolean warned = new AtomicBoolean();

        Customizer(TrustedProxies trusted) {
            this.trusted = trusted;
        }

        @Override
        public Request customize(Request request, HttpFields.Mutable responseHeaders) {
            if (!(request.getConnectionMetaData().getRemoteSocketAddress()
                            instanceof InetSocketAddress peer)
                    || peer.getAddress() == null
                    || !trusted.contains(peer.getAddress())) {
                warnOnce(request);
                return request;
            }
            HttpFields headers = fromNearestProxy(request.getHeaders());
            Request customized = jetty.customize(withHeaders(request, headers), responseHeaders);
            // Whoever checks for a forwarded request must still see what was received.
            HttpFields.Mutable seen = HttpFields.build(customized.getHeaders());
            for (HttpHeader name : List.of(HttpHeader.X_FORWARDED_FOR, HttpHeader.FORWARDED)) {
                seen.remove(name);
                request.getHeaders().getFields(name).forEach(seen::add);
            }
            return withHeaders(customized, seen.asImmutable());
        }

        private static Request withHeaders(Request request, HttpFields headers) {
            return new Request.Wrapper(request) {
                @Override
                public HttpFields getHeaders() {
                    return headers;
                }
            };
        }

        private void warnOnce(Request request) {
            HttpFields headers = request.getHeaders();
            if ((headers.contains(HttpHeader.X_FORWARDED_FOR)
                            || headers.contains(HttpHeader.X_FORWARDED_PROTO)
                            || headers.contains(HttpHeader.FORWARDED))
                    && warned.compareAndSet(false, true)) {
                log.warn(
                        "Ignoring the X-Forwarded headers from {}. If that is your reverse proxy,"
                                + " add it to security.trustedProxies; until then, links and cookies"
                                + " lose HTTPS and everybody seems to come from that address.",
                        Request.getRemoteAddr(request));
            }
        }

        private HttpFields fromNearestProxy(HttpFields received) {
            HttpFields.Mutable headers = HttpFields.build(received);
            List<String> chain = elements(received, HttpHeader.X_FORWARDED_FOR);
            if (!chain.isEmpty()) {
                // Jetty prefers this header, which a proxy that does not know it passes on as is.
                headers.remove(HttpHeader.FORWARDED);
                String client = clientIn(chain);
                if (client == null) {
                    headers.remove(HttpHeader.X_FORWARDED_FOR);
                } else {
                    headers.put(HttpHeader.X_FORWARDED_FOR, client);
                }
                return headers;
            }
            List<String> forwarded = elements(received, HttpHeader.FORWARDED);
            if (!forwarded.isEmpty()) {
                headers.put(HttpHeader.FORWARDED, forwarded.getLast());
            }
            return headers;
        }

        // Each proxy adds the address it saw at the end, so the last one that is not itself a
        // trusted proxy is the client; whatever stands before it is only a claim.
        private String clientIn(List<String> chain) {
            String client = null;
            for (String element : chain.reversed()) {
                InetAddress address = parse(element);
                if (address == null) {
                    return client;
                }
                client = address.getHostAddress();
                if (!trusted.contains(address)) {
                    return client;
                }
            }
            return client;
        }

        private static List<String> elements(HttpFields headers, HttpHeader name) {
            return headers.getValuesList(name).stream()
                    .flatMap(value -> List.of(value.split(",")).stream())
                    .map(String::strip)
                    .filter(value -> !value.isEmpty())
                    .toList();
        }

        /** Accepts an address alone or with a port, as {@code 1.2.3.4:5} or {@code [::1]:5}. */
        private static InetAddress parse(String text) {
            String address = text;
            if (text.startsWith("[")) {
                int end = text.indexOf(']');
                address = end < 0 ? text : text.substring(1, end);
            } else if (text.indexOf(':') == text.lastIndexOf(':') && text.indexOf(':') > 0) {
                address = text.substring(0, text.indexOf(':'));
            }
            try {
                return InetAddress.ofLiteral(address);
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }
}
