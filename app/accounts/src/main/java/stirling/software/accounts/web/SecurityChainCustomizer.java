package stirling.software.accounts.web;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;

/**
 * Adds a way to sign in to the browser security chain, for example {@code oauth2Login}. Beans of
 * this type run in {@code @Order} order after the module's own configuration and before the chain
 * is built; the chain for requests carrying an API key is not affected.
 *
 * <p>Only a session opened by {@link SignInSessions#open} counts as signed in. A success handler
 * must call it; whatever other authentication Spring Security stores is dropped at the next
 * request.
 */
@FunctionalInterface
public interface SecurityChainCustomizer {

    void customize(HttpSecurity http) throws Exception;
}
