package stirling.software.accounts.sso;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.StandardClaimNames;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.AccountService;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.core.Usernames;
import stirling.software.accounts.web.SignInSessions;
import stirling.software.common.model.ApplicationProperties;

/**
 * Finds or creates the account behind an identity the provider has vouched for. The identity alone
 * decides: a username or email address that matches an existing account is refused, never linked,
 * because whoever controls that name at the provider need not be who holds it here.
 *
 * <p>A {@link SsoRefusal} thrown from here reaches {@link SsoFailures} through the login filter.
 */
@Slf4j
@Component
@ConditionalOnLogin
@RequiredArgsConstructor
class SsoSignIn implements AuthenticationSuccessHandler {

    private final SsoProviders providers;
    private final AccountService accounts;
    private final SignInSessions sessions;
    private final PublicAddress address;
    private final ApplicationProperties properties;

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication) {
        OAuth2AuthenticationToken token = (OAuth2AuthenticationToken) authentication;
        SsoProvider provider =
                providers
                        .find(token.getAuthorizedClientRegistrationId())
                        .orElseThrow(() -> new SsoRefusal(SsoError.PROVIDER_UNKNOWN));
        Account account = accountFor(provider, token.getPrincipal());
        sessions.open(account, provider.id(), request, response);
        address.redirectToApp(request, response);
    }

    private Account accountFor(SsoProvider provider, OAuth2User user) {
        if (Boolean.TRUE.equals(properties.getSecurity().getOauth2().getDebugLogging())) {
            log.info(
                    "Claims from {}: {}",
                    provider.id(),
                    SsoFailures.printable(user.getAttributes().toString()));
        }
        String subject =
                user instanceof OidcUser oidc
                        ? oidc.getIdToken().getSubject()
                        : text(user.getAttribute("id"));
        if (!provider.isSubject(subject)) {
            log.warn("The subject from {} is missing or not usable", provider.id());
            throw new SsoRefusal(SsoError.SIGN_IN_FAILED);
        }
        Account account =
                accounts.findByIdentity(provider.identityKey(), subject)
                        .orElseGet(() -> create(provider, subject, user));
        if (!account.isEnabled()) {
            throw new SsoRefusal(
                    SsoError.ACCOUNT_DISABLED, account.getUsername(), Map.of("subject", subject));
        }
        return account;
    }

    private Account create(SsoProvider provider, String subject, OAuth2User user) {
        String username = username(provider, user);
        ApplicationProperties.Security.OAUTH2 settings = properties.getSecurity().getOauth2();
        if (!Boolean.TRUE.equals(settings.getAutoCreateUser())
                || Boolean.TRUE.equals(settings.getBlockRegistration())) {
            throw refusal(SsoError.REGISTRATION_BLOCKED, subject, username);
        }
        if (username == null) {
            log.warn(
                    "No \"{}\" claim from {} to use as the username; it sent {}",
                    provider.usernameClaim(),
                    provider.id(),
                    SsoFailures.printable(user.getAttributes().keySet().toString()));
            throw refusal(SsoError.USERNAME_MISSING, subject, null);
        }
        String email =
                isEmailDisowned(user) ? null : text(user.getAttribute(StandardClaimNames.EMAIL));
        boolean verified = isEmailVerified(provider, user);
        if (!verified && StandardClaimNames.EMAIL.equals(provider.usernameClaim())) {
            throw refusal(SsoError.EMAIL_UNVERIFIED, subject, username);
        }
        if (!mayJoin(provider, verified ? email : null, settings.getAllowedEmailDomains())) {
            throw refusal(SsoError.REGISTRATION_BLOCKED, subject, username);
        }
        try {
            return accounts.createExternal(
                    username,
                    text(user.getAttribute(StandardClaimNames.NAME)),
                    email,
                    provider.identityKey(),
                    subject);
        } catch (AccountProblem e) {
            // Two first sign-ins of one person can race; the slower one finds the account made.
            Optional<Account> created = accounts.findByIdentity(provider.identityKey(), subject);
            return created.orElseThrow(
                    () -> refusal(SsoError.fromCode(e.getCode()), subject, username));
        }
    }

    // Claims such as "name" contain spaces, which usernames cannot.
    private static String username(SsoProvider provider, OAuth2User user) {
        String claim = text(user.getAttribute(provider.usernameClaim()));
        return claim == null ? null : claim.replaceAll("\\s+", ".");
    }

    private static boolean isEmailDisowned(OAuth2User user) {
        return "false".equalsIgnoreCase(text(user.getAttribute(StandardClaimNames.EMAIL_VERIFIED)));
    }

    /** GitHub sends no such claim, but shows only addresses it has verified. */
    private static boolean isEmailVerified(SsoProvider provider, OAuth2User user) {
        return provider.kind() == SsoProvider.Kind.GITHUB
                || "true"
                        .equalsIgnoreCase(
                                text(user.getAttribute(StandardClaimNames.EMAIL_VERIFIED)));
    }

    private static boolean mayJoin(SsoProvider provider, String email, List<String> domains) {
        if (domains.isEmpty()) {
            return !provider.isPublic();
        }
        // A list with only blank entries was meant to restrict something, so it admits nobody.
        List<String> allowed = domains.stream().map(String::strip).toList();
        if (allowed.contains("*")) {
            return true;
        }
        String domain = email == null ? "" : email.substring(email.lastIndexOf('@') + 1);
        return !domain.isEmpty() && allowed.stream().anyMatch(domain::equalsIgnoreCase);
    }

    private static String text(Object claim) {
        boolean scalar =
                claim instanceof String || claim instanceof Number || claim instanceof Boolean;
        return scalar && StringUtils.hasText(claim.toString()) ? claim.toString().strip() : null;
    }

    private static SsoRefusal refusal(SsoError error, String subject, String username) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("subject", subject);
        if (username != null) {
            details.put(
                    "username",
                    username.substring(0, Math.min(username.length(), Usernames.MAX_LENGTH)));
        }
        return new SsoRefusal(error, null, details);
    }
}
