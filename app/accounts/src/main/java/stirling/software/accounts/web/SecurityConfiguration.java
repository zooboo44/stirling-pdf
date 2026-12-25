package stirling.software.accounts.web;

import java.util.Locale;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

import jakarta.servlet.DispatcherType;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.AccountAuthentication;
import stirling.software.accounts.core.AccountRepository;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.keys.ApiKeyAuthentication;
import stirling.software.common.model.ApplicationProperties;

/**
 * Two chains with the same access rules. A request with an API key never reads the session, so it
 * can safely skip the CSRF check; everything else is a browser request and must pass it.
 */
@Configuration
@ConditionalOnLogin
@EnableWebSecurity
@RequiredArgsConstructor
class SecurityConfiguration {

    private final ApplicationProperties properties;
    private final ProblemResponses problems;

    @Bean
    SecurityContextRepository sessionContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    CookieCsrfTokenRepository csrfTokenRepository() {
        // Readable by the web app, which copies the value into the X-XSRF-TOKEN header.
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));
        return repository;
    }

    @Bean
    @Order(1)
    SecurityFilterChain apiKeyChain(HttpSecurity http, ApiKeyAuthentication apiKeys)
            throws Exception {
        applyCommonRules(http);
        return http.securityMatcher(apiKeys.requestMatcher())
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(apiKeys.newFilter(problems), AuthorizationFilter.class)
                .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain browserChain(
            HttpSecurity http,
            SecurityContextRepository sessionContextRepository,
            CookieCsrfTokenRepository csrfTokenRepository,
            AccountRepository accounts,
            ObjectProvider<SecurityChainCustomizer> customizers)
            throws Exception {
        applyCommonRules(http);
        http.securityContext(context -> context.securityContextRepository(sessionContextRepository))
                .csrf(
                        csrf ->
                                csrf.csrfTokenRepository(csrfTokenRepository)
                                        .csrfTokenRequestHandler(new HeaderCsrfTokens())
                                        .ignoringRequestMatchers(PublicRequests.PHONE_UPLOAD + "*"))
                .addFilterAfter(
                        new SessionAccountFilter(accounts), SecurityContextHolderFilter.class);
        for (SecurityChainCustomizer customizer : customizers.orderedStream().toList()) {
            customizer.customize(http);
        }
        return http.build();
    }

    private void applyCommonRules(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests(
                        rules ->
                                rules.dispatcherTypeMatchers(
                                                DispatcherType.ERROR, DispatcherType.FORWARD)
                                        .permitAll()
                                        .requestMatchers(new PublicRequests())
                                        .permitAll()
                                        .requestMatchers(
                                                "/api/v1/accounts/me",
                                                "/api/v1/accounts/me/password",
                                                "/api/v1/accounts/session")
                                        .hasAnyRole(
                                                AccountAuthentication.MEMBER,
                                                AccountAuthentication.PASSWORD_CHANGE)
                                        .requestMatchers(
                                                "/api/v1/accounts/users/**",
                                                "/api/v1/accounts/audit/**",
                                                "/api/v1/accounts/audit.csv",
                                                "/api/v1/admin/**",
                                                "/actuator/**")
                                        .hasRole(AccountAuthentication.ADMIN)
                                        .requestMatchers(HttpMethod.POST, "/api/v1/settings/**")
                                        .hasRole(AccountAuthentication.ADMIN)
                                        .requestMatchers("/api/v1/accounts/**", "/api/v1/spaces/**")
                                        .hasRole(AccountAuthentication.MEMBER)
                                        .anyRequest()
                                        .hasAnyRole(
                                                AccountAuthentication.MEMBER,
                                                AccountAuthentication.LOOPBACK))
                .exceptionHandling(
                        handling ->
                                handling.authenticationEntryPoint(problems)
                                        .accessDeniedHandler(problems))
                .cors(Customizer.withDefaults())
                .headers(this::configureHeaders)
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable);
    }

    private void configureHeaders(HeadersConfigurer<HttpSecurity> headers) {
        // Whoever terminates TLS decides on HSTS; it would outlive this server on its host name.
        headers.httpStrictTransportSecurity(HeadersConfigurer.HstsConfig::disable);
        String option = properties.getSecurity().getXFrameOptions();
        switch (option == null ? "" : option.toUpperCase(Locale.ROOT)) {
            case "DISABLED" -> headers.frameOptions(HeadersConfigurer.FrameOptionsConfig::disable);
            case "SAMEORIGIN" ->
                    headers.frameOptions(HeadersConfigurer.FrameOptionsConfig::sameOrigin);
            default -> headers.frameOptions(HeadersConfigurer.FrameOptionsConfig::deny);
        }
    }
}
