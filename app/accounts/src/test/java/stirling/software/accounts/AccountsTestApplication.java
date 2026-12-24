package stirling.software.accounts;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import stirling.software.common.model.ApplicationProperties;
import stirling.software.common.service.UserServiceInterface;

/** Scans the module the way the real application does, next to a few stand-in endpoints. */
@Configuration
@EnableAutoConfiguration
@EnableConfigurationProperties
@ComponentScan(
        basePackages = "stirling.software.accounts",
        excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = ".*Test(\\$.*)?"))
public class AccountsTestApplication {

    // A @Bean rather than an import, which would also run its own @Bean methods and need a
    // settings.yml on disk.
    @Bean
    ApplicationProperties applicationProperties() {
        return new ApplicationProperties();
    }

    @RestController
    static class StandInEndpoints {

        private final ObjectProvider<UserServiceInterface> users;

        StandInEndpoints(ObjectProvider<UserServiceInterface> users) {
            this.users = users;
        }

        @PostMapping("/api/v1/misc/whoami")
        String tool() {
            UserServiceInterface service = users.getIfAvailable();
            return service == null ? "open" : String.valueOf(service.getCurrentUsername());
        }

        @GetMapping("/api/v1/config/app-config")
        String appConfig() {
            return "config";
        }

        @GetMapping("/api/v1/config/endpoints-enabled")
        String privateConfig() {
            return "private";
        }

        @GetMapping("/api/v1/info/status")
        String health() {
            return "up";
        }

        @GetMapping(value = "/", produces = MediaType.TEXT_HTML_VALUE)
        String page() {
            return "<html></html>";
        }

        @PostMapping("/api/v1/settings/update-enable-analytics")
        String serverSetting() {
            return "updated";
        }
    }
}
