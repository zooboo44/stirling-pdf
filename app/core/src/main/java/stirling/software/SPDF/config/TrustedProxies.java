package stirling.software.SPDF.config;

import java.net.InetAddress;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import lombok.extern.slf4j.Slf4j;

/** The addresses that {@code security.trustedProxies} lists. */
@Slf4j
final class TrustedProxies {

    private static final List<String> PRIVATE =
            List.of(
                    "127.0.0.0/8",
                    "::1",
                    "10.0.0.0/8",
                    "172.16.0.0/12",
                    "192.168.0.0/16",
                    "169.254.0.0/16",
                    "fc00::/7",
                    "fe80::/10");

    private final List<Range> ranges;

    private record Range(byte[] network, int prefix) {

        static Range parse(String text) {
            int slash = text.indexOf('/');
            byte[] network =
                    InetAddress.ofLiteral(slash < 0 ? text : text.substring(0, slash)).getAddress();
            int bits = network.length * Byte.SIZE;
            int prefix = slash < 0 ? bits : Integer.parseInt(text.substring(slash + 1));
            if (prefix < 0 || prefix > bits) {
                throw new IllegalArgumentException("Prefix out of range");
            }
            return new Range(network, prefix);
        }

        boolean contains(byte[] address) {
            if (address.length != network.length) {
                return false;
            }
            int bytes = prefix / Byte.SIZE;
            int mask = 0xFF00 >> (prefix % Byte.SIZE);
            return Arrays.equals(network, 0, bytes, address, 0, bytes)
                    && (bytes == address.length
                            || (network[bytes] & mask) == (address[bytes] & mask));
        }
    }

    /**
     * @param configured addresses and CIDR ranges; empty for every private one, "none" for nobody
     */
    TrustedProxies(List<String> configured) {
        List<String> given =
                configured.stream().map(String::strip).filter(text -> !text.isEmpty()).toList();
        ranges =
                (given.isEmpty() ? PRIVATE : given)
                        .stream()
                                .filter(text -> !"none".equalsIgnoreCase(text))
                                .map(TrustedProxies::parse)
                                .filter(Objects::nonNull)
                                .toList();
    }

    boolean contains(InetAddress address) {
        byte[] bytes = address.getAddress();
        return ranges.stream().anyMatch(range -> range.contains(bytes));
    }

    private static Range parse(String text) {
        try {
            return Range.parse(text);
        } catch (IllegalArgumentException e) {
            log.warn("Ignoring \"{}\" in security.trustedProxies: not an address or range", text);
            return null;
        }
    }
}
