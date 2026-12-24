package stirling.software.accounts.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.test.web.servlet.MockMvc;

import stirling.software.accounts.AccountsTestApplication;

@SpringBootTest(classes = AccountsTestApplication.class, properties = "security.enableLogin=false")
@AutoConfigureMockMvc
class AuditLoginDisabledTest {

    @Autowired private MockMvc mvc;
    @Autowired private ApplicationContext context;

    @Test
    void leavesNothingOfTheAuditLogRunning() throws Exception {
        assertThat(Arrays.stream(context.getBeanDefinitionNames()).map(context::getType))
                .filteredOn(type -> type != null)
                .extracting(Class::getName)
                .noneMatch(name -> name.startsWith("stirling.software.accounts.audit."));
        mvc.perform(get("/api/v1/accounts/audit")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/accounts/audit.csv")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/misc/whoami")).andExpect(status().isOk());
    }
}
