package stirling.software.accounts.keys;

import java.net.InetAddress;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

final class LoopbackAddress {

    // The server rewrites the remote address from these, so with one present the address is
    // whatever the client claims. The application's own calls never send them.
    private static final List<String> FORWARDING_HEADERS =
            List.of("Forwarded", "X-Forwarded-For", "X-Real-IP");

    private LoopbackAddress() {}

    static boolean isSourceOf(HttpServletRequest request) {
        if (FORWARDING_HEADERS.stream().anyMatch(name -> request.getHeader(name) != null)) {
            return false;
        }
        String address = request.getRemoteAddr();
        if (address == null) {
            return false;
        }
        if (address.startsWith("[") && address.endsWith("]")) {
            address = address.substring(1, address.length() - 1);
        }
        try {
            return InetAddress.ofLiteral(address).isLoopbackAddress();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
