package stirling.software.common.config;

import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import stirling.software.common.model.ApplicationProperties;

/**
 * Names the server in every JSON log line, so several servers sending logs to one place stay
 * distinguishable. Defaults {@value #NODE_NAME_PROPERTY} to {@code cluster.node.id}, else the host
 * name when JSON logs are on; a value set anywhere else wins.
 *
 * <p>Runs before logging initialises, which is when Spring's ECS encoder reads the property.
 */
public class LogNodeNamePostProcessor implements EnvironmentPostProcessor, Ordered {

    public static final String NODE_NAME_PROPERTY = "logging.structured.ecs.service.node-name";

    static final String SOURCE_NAME = "stirlingLogNodeName";

    @Override
    public int getOrder() {
        return ConfigDataEnvironmentPostProcessor.ORDER + 1;
    }

    @Override
    public void postProcessEnvironment(
            ConfigurableEnvironment environment, SpringApplication application) {
        if (hasText(environment.getProperty(NODE_NAME_PROPERTY))) {
            return;
        }
        String name = environment.getProperty("cluster.node.id");
        // The host name lookup can block on DNS, so only pay for it when a log line will carry it.
        if (!hasText(name) && needsNodeName(environment)) {
            name = ApplicationProperties.Cluster.localHostname();
        }
        if (hasText(name)) {
            environment
                    .getPropertySources()
                    .addLast(
                            new MapPropertySource(
                                    SOURCE_NAME, Map.of(NODE_NAME_PROPERTY, name.trim())));
        }
    }

    static boolean needsNodeName(ConfigurableEnvironment environment) {
        return "json".equalsIgnoreCase(trim(environment.getProperty("system.logFormat")));
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
