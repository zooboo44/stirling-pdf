package stirling.software.accounts.core;

import java.util.List;

import org.springframework.boot.autoconfigure.AutoConfigurationImportFilter;
import org.springframework.boot.autoconfigure.AutoConfigurationMetadata;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;

import stirling.software.common.configuration.LoginEnabledCondition;

/**
 * Drops the security, JDBC and JPA auto-configurations while login is off. They switch on when
 * their libraries are on the classpath, which this module always puts there, and would otherwise
 * lock every endpoint and open a database.
 */
public class AccountsAutoConfigurationFilter
        implements AutoConfigurationImportFilter, EnvironmentAware {

    private static final List<String> LOGIN_ONLY_PACKAGES =
            List.of(
                    "org.springframework.boot.security.",
                    "org.springframework.boot.jdbc.",
                    "org.springframework.boot.sql.",
                    "org.springframework.boot.jpa.",
                    "org.springframework.boot.hibernate.",
                    "org.springframework.boot.persistence.",
                    "org.springframework.boot.data.jpa.",
                    "org.springframework.boot.transaction.");

    // Would create an in-memory user and log its generated password.
    private static final String DEFAULT_USER =
            "org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration";

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public boolean[] match(String[] candidates, AutoConfigurationMetadata metadata) {
        boolean loginEnabled = LoginEnabledCondition.isLoginEnabled(environment);
        boolean[] keep = new boolean[candidates.length];
        for (int i = 0; i < candidates.length; i++) {
            keep[i] = candidates[i] == null || keeps(candidates[i], loginEnabled);
        }
        return keep;
    }

    private static boolean keeps(String candidate, boolean loginEnabled) {
        if (loginEnabled) {
            return !DEFAULT_USER.equals(candidate);
        }
        return LOGIN_ONLY_PACKAGES.stream().noneMatch(candidate::startsWith);
    }
}
