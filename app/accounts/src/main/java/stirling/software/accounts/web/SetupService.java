package stirling.software.accounts.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Map;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import stirling.software.accounts.core.Account;
import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AccountEvents;
import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.AccountRole;
import stirling.software.accounts.core.AccountService;
import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.common.model.ApplicationProperties;

/**
 * Creates the first administrator, from {@code security.initialLogin} or from whoever can read the
 * one-time code in the server log. Runs before the web server accepts requests.
 */
@Slf4j
@Service
@ConditionalOnLogin
@RequiredArgsConstructor
class SetupService implements SmartInitializingSingleton {

    // No 0/O or 1/I/L: the code is read from a log and typed.
    private static final String CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final int CODE_LENGTH = 24;
    private static final int CODE_GROUP = 6;

    private final AccountService accounts;
    private final AccountEvents events;
    private final ApplicationProperties properties;

    private String code;

    @Override
    public synchronized void afterSingletonsInstantiated() {
        if (!accounts.isSetupRequired() || createInitialLogin()) {
            return;
        }
        code = newCode();
        log.warn(
                "No accounts exist yet. Open the web app and enter this one-time setup code to"
                        + " create the administrator: {}",
                code);
    }

    /**
     * @throws AccountProblem 409 once any account exists, 403 for a wrong code
     */
    synchronized Account setUp(String givenCode, String username, String password) {
        if (!accounts.isSetupRequired()) {
            throw new AccountProblem(
                    HttpStatus.CONFLICT, "setup_closed", "This server is already set up.");
        }
        if (!isCode(givenCode)) {
            events.failed(AccountEvent.SETUP, null, Map.of("reason", "wrong_code"));
            throw new AccountProblem(
                    HttpStatus.FORBIDDEN,
                    "setup_code_wrong",
                    "That is not the setup code from the server log.");
        }
        Account admin = createAdmin(username, password);
        code = null;
        events.succeeded(AccountEvent.SETUP, admin.getUsername(), Map.of());
        return admin;
    }

    synchronized String currentCode() {
        return code;
    }

    private boolean createInitialLogin() {
        ApplicationProperties.Security.InitialLogin login =
                properties.getSecurity().getInitialLogin();
        if (isBlank(login.getUsername()) || isBlank(login.getPassword())) {
            return false;
        }
        try {
            createAdmin(login.getUsername(), login.getPassword());
            log.info("Created the administrator named in security.initialLogin");
            return true;
        } catch (AccountProblem e) {
            log.error("Ignoring security.initialLogin: {}", e.getMessage());
            return false;
        }
    }

    private Account createAdmin(String username, String password) {
        return accounts.create(
                new AccountService.NewAccount(
                        username,
                        password == null ? "" : password,
                        null,
                        null,
                        AccountRole.ADMIN,
                        false));
    }

    private boolean isCode(String given) {
        if (code == null || given == null) {
            return false;
        }
        return MessageDigest.isEqual(
                code.getBytes(StandardCharsets.UTF_8),
                given.strip().getBytes(StandardCharsets.UTF_8));
    }

    private static String newCode() {
        SecureRandom random = new SecureRandom();
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < CODE_LENGTH; i++) {
            if (i > 0 && i % CODE_GROUP == 0) {
                text.append('-');
            }
            text.append(CODE_ALPHABET.charAt(random.nextInt(CODE_ALPHABET.length())));
        }
        return text.toString();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
