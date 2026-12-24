package stirling.software.accounts.core;

import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;

import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;

import lombok.extern.slf4j.Slf4j;

import stirling.software.common.configuration.InstallationPathConfig;
import stirling.software.common.model.ApplicationProperties;

@Slf4j
@Configuration
@ConditionalOnLogin
@EntityScan("stirling.software.accounts")
@EnableJpaRepositories("stirling.software.accounts")
public class AccountsConfiguration {

    private static final String PASSWORD_SCHEME = "pbkdf2@SpringSecurity_v5_8";

    /**
     * An H2 file in the configuration directory unless {@code spring.datasource.url} names another
     * database.
     */
    @Bean
    JdbcConnectionDetails accountsDatabase(
            Environment environment, ApplicationProperties properties) {
        ApplicationProperties.Datasource configured = properties.getSystem().getDatasource();
        if (configured != null && configured.isEnableCustomDatabase()) {
            log.warn(
                    "system.datasource.enableCustomDatabase is not supported; accounts use the"
                            + " embedded database unless spring.datasource.url is set");
        }
        String url = environment.getProperty("spring.datasource.url");
        return new Database(
                url == null || url.isBlank() ? embeddedUrl() : url,
                environment.getProperty("spring.datasource.username", "sa"),
                environment.getProperty("spring.datasource.password", ""));
    }

    private static String embeddedUrl() {
        // H2 rejects a relative path that does not start with "./".
        Path file = Path.of(InstallationPathConfig.getConfigPath(), "accounts").toAbsolutePath();
        return "jdbc:h2:file:" + file.normalize() + ";DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE";
    }

    /** PBKDF2 rather than the usual bcrypt default, which rejects passwords over 72 bytes. */
    @Bean
    PasswordEncoder accountPasswordEncoder() {
        return new DelegatingPasswordEncoder(
                PASSWORD_SCHEME,
                Map.of(PASSWORD_SCHEME, Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8()));
    }

    @Bean
    Clock accountsClock() {
        return Clock.systemUTC();
    }

    private record Database(String url, String username, String password)
            implements JdbcConnectionDetails {

        @Override
        public String getJdbcUrl() {
            return url;
        }

        @Override
        public String getUsername() {
            return username;
        }

        @Override
        public String getPassword() {
            return password;
        }

        @Override
        public String toString() {
            return "Database[" + url + "]";
        }
    }
}
