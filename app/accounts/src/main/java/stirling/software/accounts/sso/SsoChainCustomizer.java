package stirling.software.accounts.sso;

import java.time.Duration;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.web.SecurityChainCustomizer;

/** Adds the authorization and callback paths, and nothing at all while no provider is in use. */
@Component
@ConditionalOnLogin
@RequiredArgsConstructor
class SsoChainCustomizer implements SecurityChainCustomizer {

    private static final Duration PROVIDER_TIMEOUT = Duration.ofSeconds(15);

    private final SsoProviders providers;
    private final ProviderRegistrations registrations;
    private final SsoSignIn signIn;
    private final SsoFailures failures;

    @Override
    public void customize(HttpSecurity http) throws Exception {
        if (providers.isEmpty()) {
            return;
        }
        DefaultOAuth2UserService userService = userService();
        OidcUserService oidcUserService = new OidcUserService();
        oidcUserService.setOauth2UserService(userService);
        http.oauth2Login(
                login ->
                        login.clientRegistrationRepository(registrations::get)
                                .authorizedClientRepository(new DiscardedTokens())
                                // Naming one stops Spring Security generating a page of its own.
                                .loginPage("/login")
                                .tokenEndpoint(
                                        token -> token.accessTokenResponseClient(tokenClient()))
                                .userInfoEndpoint(
                                        userInfo ->
                                                userInfo.userService(userService)
                                                        .oidcUserService(oidcUserService))
                                .successHandler(signIn)
                                .failureHandler(failures)
                                .withObjectPostProcessor(new KeepSessionUntilAccepted())
                                .withObjectPostProcessor(new HandleFailureToStart()));
    }

    // Spring Security's own clients for these two calls wait without limit.
    private static SimpleClientHttpRequestFactory requestFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(PROVIDER_TIMEOUT);
        factory.setReadTimeout(PROVIDER_TIMEOUT);
        return factory;
    }

    private static RestClientAuthorizationCodeTokenResponseClient tokenClient() {
        RestClientAuthorizationCodeTokenResponseClient client =
                new RestClientAuthorizationCodeTokenResponseClient();
        client.setRestClient(
                RestClient.builder()
                        .requestFactory(requestFactory())
                        .configureMessageConverters(
                                converters ->
                                        converters
                                                .addCustomConverter(new FormHttpMessageConverter())
                                                .addCustomConverter(
                                                        new OAuth2AccessTokenResponseHttpMessageConverter()))
                        .defaultStatusHandler(new OAuth2ErrorResponseErrorHandler())
                        .build());
        return client;
    }

    private static DefaultOAuth2UserService userService() {
        RestTemplate rest = new RestTemplate(requestFactory());
        rest.setErrorHandler(new OAuth2ErrorResponseErrorHandler());
        DefaultOAuth2UserService service = new DefaultOAuth2UserService();
        service.setRestOperations(rest);
        return service;
    }

    /**
     * The login filter would store the provider's identity in the session before {@link SsoSignIn}
     * has decided, so a refused sign-in would also end the session already open in that browser.
     */
    private static final class KeepSessionUntilAccepted
            implements ObjectPostProcessor<OAuth2LoginAuthenticationFilter> {

        @Override
        public <O extends OAuth2LoginAuthenticationFilter> O postProcess(O filter) {
            filter.setSecurityContextRepository(new NullSecurityContextRepository());
            return filter;
        }
    }

    /** By default a sign-in that cannot start, as when discovery fails, answers 500. */
    private final class HandleFailureToStart
            implements ObjectPostProcessor<OAuth2AuthorizationRequestRedirectFilter> {

        @Override
        public <O extends OAuth2AuthorizationRequestRedirectFilter> O postProcess(O filter) {
            filter.setAuthenticationFailureHandler(failures);
            return filter;
        }
    }

    /** The tokens have served their purpose once the claims are read. */
    private static final class DiscardedTokens implements OAuth2AuthorizedClientRepository {

        @Override
        public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(
                String registrationId, Authentication principal, HttpServletRequest request) {
            return null;
        }

        @Override
        public void saveAuthorizedClient(
                OAuth2AuthorizedClient client,
                Authentication principal,
                HttpServletRequest request,
                HttpServletResponse response) {}

        @Override
        public void removeAuthorizedClient(
                String registrationId,
                Authentication principal,
                HttpServletRequest request,
                HttpServletResponse response) {}
    }
}
