package stirling.software.accounts.spaces;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import stirling.software.accounts.AccountsTestApplication;

@SpringBootTest(classes = AccountsTestApplication.class, properties = "security.enableLogin=false")
@AutoConfigureMockMvc
class SpacesLoginDisabledTest {

    @TempDir private static Path storage;

    @Autowired private MockMvc mvc;
    @Autowired private ApplicationContext context;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("storage.local.basePath", storage::toString);
    }

    @Test
    void hasNoEndpointsComponentsOrFolder() throws Exception {
        String files = "/api/v1/spaces/" + UUID.randomUUID() + "/files";

        mvc.perform(get("/api/v1/spaces")).andExpect(status().isNotFound());
        mvc.perform(get(files)).andExpect(status().isNotFound());
        mvc.perform(multipart(files).file("file", new byte[1])).andExpect(status().isNotFound());

        assertThat(Arrays.stream(context.getBeanDefinitionNames()).map(context::getType))
                .filteredOn(type -> type != null)
                .extracting(Class::getName)
                .noneMatch(name -> name.startsWith("stirling.software.accounts.spaces."));
        assertThat(storage).isEmptyDirectory();
    }
}
