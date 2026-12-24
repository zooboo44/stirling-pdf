package stirling.software.accounts.sso;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.test.web.servlet.MockMvc;

import stirling.software.accounts.AccountsIntegrationTest;
import stirling.software.accounts.AccountsTestApplication;

class SsoOffTest {

    @Nested
    class WithoutProviders extends AccountsIntegrationTest {

        @Test
        void addsNoPaths() throws Exception {
            read("/api/v1/accounts/status", null).andExpect(jsonPath("$.providers").isEmpty());
            read("/oauth2/authorization/oidc", null).andExpect(status().isNotFound());
            read("/login/oauth2/code/oidc", null).andExpect(status().isNotFound());
            read("/login", null).andExpect(status().isNotFound());
        }
    }

    @Nested
    @SpringBootTest(
            classes = AccountsTestApplication.class,
            properties = {
                "security.enableLogin=false",
                "security.oauth2.enabled=true",
                "security.oauth2.issuer=http://localhost:1",
                "security.oauth2.clientId=app",
                "security.oauth2.clientSecret=secret"
            })
    @AutoConfigureMockMvc
    class WithLoginOff {

        @Autowired private MockMvc mvc;
        @Autowired private ApplicationContext context;

        @Test
        void leavesEverythingAbsent() throws Exception {
            mvc.perform(get("/oauth2/authorization/oidc")).andExpect(status().isNotFound());
            mvc.perform(get("/login/oauth2/code/oidc")).andExpect(status().isNotFound());
            mvc.perform(get("/api/v1/accounts/status")).andExpect(status().isNotFound());
            assertThat(context.getBeanNamesForType(SsoProviders.class)).isEmpty();
            assertThat(context.getBeanNamesForType(SsoChainCustomizer.class)).isEmpty();
            assertThat(context.getBeanNamesForType(ProviderRegistrations.class)).isEmpty();
        }
    }
}
