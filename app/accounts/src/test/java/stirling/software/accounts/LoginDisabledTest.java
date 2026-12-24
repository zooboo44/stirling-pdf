package stirling.software.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;

import jakarta.persistence.EntityManagerFactory;

import stirling.software.common.service.UserServiceInterface;

@SpringBootTest(classes = AccountsTestApplication.class, properties = "security.enableLogin=false")
@AutoConfigureMockMvc
class LoginDisabledTest {

    @Autowired private MockMvc mvc;
    @Autowired private ApplicationContext context;

    @Test
    void leavesEveryEndpointOpen() throws Exception {
        mvc.perform(post("/api/v1/misc/whoami"))
                .andExpect(status().isOk())
                .andExpect(content().string("open"))
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(header().doesNotExist("X-Frame-Options"));
        mvc.perform(get("/api/v1/config/endpoints-enabled")).andExpect(status().isOk());
    }

    @Test
    void doesNotServeTheAccountEndpoints() throws Exception {
        mvc.perform(get("/api/v1/accounts/status")).andExpect(status().isNotFound());
    }

    @Test
    void startsNoDatabaseAndNoSecurity() {
        assertThat(context.getBeanNamesForType(DataSource.class)).isEmpty();
        assertThat(context.getBeanNamesForType(EntityManagerFactory.class)).isEmpty();
        assertThat(context.getBeanNamesForType(SecurityFilterChain.class)).isEmpty();
        assertThat(context.getBeanNamesForType(UserServiceInterface.class)).isEmpty();
    }

    // Fails when a new component forgets @ConditionalOnLogin.
    @Test
    void registersNoneOfTheModulesComponents() {
        assertThat(Arrays.stream(context.getBeanDefinitionNames()).map(context::getType))
                .filteredOn(type -> type != null)
                .extracting(Class::getName)
                .filteredOn(name -> name.startsWith("stirling.software.accounts."))
                .allMatch(name -> name.contains("AccountsTestApplication"));
    }
}
