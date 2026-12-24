package stirling.software.accounts.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.ResultActions;

import stirling.software.accounts.AccountsIntegrationTest;
import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AccountRole;
import stirling.software.common.model.ApplicationProperties;

class SetupTest extends AccountsIntegrationTest {

    @Autowired private SetupService setup;
    @Autowired private ApplicationProperties properties;

    @BeforeEach
    void startServer() {
        setup.afterSingletonsInstantiated();
    }

    @AfterEach
    void clearInitialLogin() {
        properties.getSecurity().setInitialLogin(new ApplicationProperties.Security.InitialLogin());
    }

    @Test
    void createsTheFirstAdministratorOnceOnly() throws Exception {
        String code = setup.currentCode();
        read("/api/v1/accounts/status", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.setupRequired").value(true))
                .andExpect(jsonPath("$.passwordSignIn").value(true))
                .andExpect(jsonPath("$.providers").isEmpty());

        setUp(code, "owner")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("ADMIN"));

        setUp(code, "second")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("setup_closed"));
        assertThat(setup.currentCode()).isNull();
        assertThat(accounts.count()).isEqualTo(1);
        read("/api/v1/accounts/status", null).andExpect(jsonPath("$.setupRequired").value(false));
        signIn("owner");
        assertThat(events.last(AccountEvent.SETUP).outcome())
                .isEqualTo(AccountEvent.Outcome.SUCCESS);
    }

    @Test
    void refusesAWrongCode() throws Exception {
        setUp("WRONG", "owner")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("setup_code_wrong"));
        send(
                        HttpMethod.POST,
                        "/api/v1/accounts/setup",
                        null,
                        Map.of("username", "owner", "password", PASSWORD))
                .andExpect(status().isForbidden());
        assertThat(accounts.count()).isZero();
    }

    @Test
    void keepsTheCodeWhenTheNewPasswordIsRefused() throws Exception {
        String code = setup.currentCode();
        send(
                        HttpMethod.POST,
                        "/api/v1/accounts/setup",
                        null,
                        Map.of("code", code, "username", "owner", "password", "short"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("password_length"));

        setUp(code, "owner").andExpect(status().isCreated());
    }

    @Test
    void usesTheConfiguredInitialLoginInsteadOfACode() throws Exception {
        configureInitialLogin("configured", PASSWORD);

        setup.afterSingletonsInstantiated();

        assertThat(accounts.findAll())
                .singleElement()
                .matches(account -> account.getRole() == AccountRole.ADMIN);
        signIn("configured");
    }

    @Test
    void fallsBackToACodeWhenTheConfiguredPasswordIsTooShort() {
        configureInitialLogin("configured", "short");

        setup.afterSingletonsInstantiated();

        assertThat(accounts.count()).isZero();
        assertThat(setup.currentCode()).isNotBlank();
    }

    private void configureInitialLogin(String username, String password) {
        ApplicationProperties.Security.InitialLogin login =
                new ApplicationProperties.Security.InitialLogin();
        login.setUsername(username);
        login.setPassword(password);
        properties.getSecurity().setInitialLogin(login);
    }

    private ResultActions setUp(String code, String username) throws Exception {
        return send(
                HttpMethod.POST,
                "/api/v1/accounts/setup",
                null,
                Map.of("code", code, "username", username, "password", PASSWORD));
    }
}
