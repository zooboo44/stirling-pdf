package stirling.software.accounts.sso;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.web.util.UriComponentsBuilder;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.util.JSONObjectUtils;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * An OpenID Connect provider on localhost that signs real tokens and checks what a real one would:
 * client credentials, the redirect address and the PKCE verifier. Also answers like GitHub when the
 * request did not ask for {@code openid}. Any path is an issuer; {@code /slash/} keeps its slash.
 */
final class StubProvider implements AutoCloseable {

    static final String CLIENT_ID = "app";
    static final String CLIENT_SECRET = "s3cret-value";

    private static final String DISCOVERY = "/.well-known/openid-configuration";

    /** Null as a value removes the claim. */
    record Person(Map<String, Object> claims, boolean forged) {

        static Person of(Object... claims) {
            Map<String, Object> map = new LinkedHashMap<>();
            for (int i = 0; i < claims.length; i += 2) {
                map.put((String) claims[i], claims[i + 1]);
            }
            return new Person(map, false);
        }

        Person signedByAnotherKey() {
            return new Person(claims, true);
        }
    }

    private record Grant(Person person, Map<String, String> request) {}

    private final HttpServer server;
    private final int port;
    private final RSAKey key;
    private final RSAKey foreignKey;
    private final Map<String, Grant> grants = new ConcurrentHashMap<>();
    private final Map<String, Map<String, Object>> userInfo = new ConcurrentHashMap<>();
    private final List<String> issuedTokens = new ArrayList<>();

    /** Who signs in at the authorization page. */
    private volatile Person visitor = Person.of("sub", "visitor");

    private StubProvider(int port) throws IOException, JOSEException {
        this.server =
                HttpServer.create(
                        new InetSocketAddress(InetAddress.getByName("localhost"), port), 0);
        this.port = server.getAddress().getPort();
        this.key = new RSAKeyGenerator(2048).keyID("k").generate();
        this.foreignKey = new RSAKeyGenerator(2048).keyID("k").generate();
        server.createContext("/", this::handle);
        server.start();
    }

    static StubProvider start() {
        return start(0);
    }

    static StubProvider start(int port) {
        try {
            return new StubProvider(port);
        } catch (IOException | JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    String url(String path) {
        return "http://localhost:" + port + path;
    }

    List<String> issuedTokens() {
        return issuedTokens;
    }

    void visitor(Person person) {
        visitor = person;
    }

    /**
     * Lets the person through and returns the address the browser is sent back to.
     *
     * @param authorizationUrl where the application redirected the browser
     */
    URI authorize(String authorizationUrl, Person person) {
        Map<String, String> request = query(URI.create(authorizationUrl).getRawQuery());
        String code = UUID.randomUUID().toString();
        grants.put(code, new Grant(person, request));
        return UriComponentsBuilder.fromUriString(request.get("redirect_uri"))
                .queryParam("code", code)
                .queryParam("state", "{state}")
                .encode()
                .buildAndExpand(request.get("state"))
                .toUri();
    }

    static Map<String, String> query(String text) {
        Map<String, String> values = new LinkedHashMap<>();
        for (String pair : text.split("&")) {
            String[] parts = pair.split("=", 2);
            values.put(
                    parts[0],
                    parts.length < 2 ? "" : URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
        }
        return values;
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        try (exchange) {
            if (path.endsWith(DISCOVERY)) {
                String issuer = path.substring(0, path.length() - DISCOVERY.length());
                answer(exchange, 200, metadata("/slash".equals(issuer) ? "/slash/" : issuer));
            } else if ("/authorize".equals(path)) {
                URI back = authorize(url(exchange.getRequestURI().toString()), visitor);
                exchange.getResponseHeaders().set("Location", back.toString());
                exchange.sendResponseHeaders(302, -1);
            } else if ("/token".equals(path)) {
                token(exchange);
            } else if ("/jwks".equals(path)) {
                answer(exchange, 200, new JWKSet(key.toPublicJWK()).toJSONObject());
            } else if ("/userinfo".equals(path)) {
                String token = exchange.getRequestHeaders().getFirst("Authorization");
                answer(exchange, 200, userInfo.get(token.substring("Bearer ".length())));
            } else {
                exchange.sendResponseHeaders(404, -1);
            }
        }
    }

    private Map<String, Object> metadata(String issuerPath) {
        return Map.of(
                "issuer", url(issuerPath),
                "authorization_endpoint", url("/authorize"),
                "token_endpoint", url("/token"),
                "jwks_uri", url("/jwks"),
                "userinfo_endpoint", url("/userinfo"),
                "response_types_supported", List.of("code"),
                "subject_types_supported", List.of("public"),
                "id_token_signing_alg_values_supported", List.of("RS256"));
    }

    private void token(HttpExchange exchange) throws IOException {
        Map<String, String> form =
                query(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        String credentials =
                Base64.getEncoder()
                        .encodeToString(
                                (CLIENT_ID + ":" + CLIENT_SECRET).getBytes(StandardCharsets.UTF_8));
        if (!("Basic " + credentials)
                .equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            answer(exchange, 401, Map.of("error", "invalid_client"));
            return;
        }
        Grant grant = grants.remove(form.get("code"));
        if (grant == null
                || !grant.request().get("redirect_uri").equals(form.get("redirect_uri"))
                || !challenge(form.get("code_verifier"))
                        .equals(grant.request().get("code_challenge"))) {
            answer(exchange, 400, Map.of("error", "invalid_grant"));
            return;
        }
        String accessToken = "access-" + UUID.randomUUID();
        issuedTokens.add(accessToken);
        Map<String, Object> claims = new LinkedHashMap<>(grant.person().claims());
        claims.values().removeIf(value -> value == null);
        userInfo.put(accessToken, claims);
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("access_token", accessToken);
        answer.put("token_type", "Bearer");
        answer.put("expires_in", 300);
        if (List.of(grant.request().get("scope").split(" ")).contains("openid")) {
            String idToken = idToken(grant);
            issuedTokens.add(idToken);
            answer.put("id_token", idToken);
        }
        answer(exchange, 200, answer);
    }

    private String idToken(Grant grant) {
        Instant now = Instant.now();
        JWTClaimsSet.Builder claims =
                new JWTClaimsSet.Builder()
                        .issuer(url(""))
                        .audience(CLIENT_ID)
                        .issueTime(Date.from(now))
                        .expirationTime(Date.from(now.plusSeconds(300)))
                        .claim("nonce", grant.request().get("nonce"));
        grant.person().claims().forEach(claims::claim);
        SignedJWT token =
                new SignedJWT(
                        new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("k").build(),
                        claims.build());
        try {
            token.sign(new RSASSASigner(grant.person().forged() ? foreignKey : key));
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
        return token.serialize();
    }

    private static String challenge(String verifier) {
        if (verifier == null) {
            return "";
        }
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void answer(HttpExchange exchange, int status, Map<String, Object> json) {
        byte[] body = JSONObjectUtils.toJSONString(json).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        try {
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
