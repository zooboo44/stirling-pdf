package stirling.software.accounts.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import stirling.software.common.configuration.LoginEnabledCondition;

class LoginEnabledConditionTest {

    private final StandardEnvironment environment = new StandardEnvironment();

    @ParameterizedTest
    @CsvSource({"true,true", "TRUE,true", "yes,true", "1,true", "false,false", "no,false"})
    void readsTheEnvironmentVariable(String value, boolean expected) {
        addVariable(value);

        assertThat(LoginEnabledCondition.isLoginEnabled(environment)).isEqualTo(expected);
    }

    @Test
    void readsTheKeyAsSettingsYmlSpellsIt() {
        addSetting(true);

        assertThat(LoginEnabledCondition.isLoginEnabled(environment)).isTrue();
    }

    @Test
    void letsTheEnvironmentVariableOverrideSettingsYml() {
        addVariable("false");
        addSetting(true);

        assertThat(LoginEnabledCondition.isLoginEnabled(environment)).isFalse();
    }

    @Test
    void isOffWhenNothingIsConfigured() {
        assertThat(LoginEnabledCondition.isLoginEnabled(environment)).isFalse();
    }

    @Test
    void keepsSecurityAndDatabaseAutoConfigurationOnlyWithLogin() {
        String[] candidates = {
            "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration",
            "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
            "org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration",
            null
        };
        AccountsAutoConfigurationFilter filter = new AccountsAutoConfigurationFilter();
        filter.setEnvironment(environment);

        assertThat(filter.match(candidates, null)).containsExactly(false, false, true, true);

        addSetting(true);

        assertThat(filter.match(candidates, null)).containsExactly(true, true, true, true);
    }

    private void addVariable(String value) {
        environment
                .getPropertySources()
                .addFirst(
                        new SystemEnvironmentPropertySource(
                                "test-systemEnvironment", Map.of("SECURITY_ENABLELOGIN", value)));
        ConfigurationPropertySources.attach(environment);
    }

    private void addSetting(boolean value) {
        environment
                .getPropertySources()
                .addLast(new MapPropertySource("settings", Map.of("security.enableLogin", value)));
        ConfigurationPropertySources.attach(environment);
    }
}
