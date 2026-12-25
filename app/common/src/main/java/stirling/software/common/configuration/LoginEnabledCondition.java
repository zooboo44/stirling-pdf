package stirling.software.common.configuration;

import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;

/** Matches while {@code security.enableLogin} is on. */
public class LoginEnabledCondition implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        return isLoginEnabled(context.getEnvironment());
    }

    /**
     * Uses the binder that also fills {@code ApplicationProperties}, so both accept the same
     * spellings ({@code yes}, {@code 1}, {@code SECURITY_ENABLELOGIN}). A stricter reading here
     * would leave the app open while its configuration says login is on.
     */
    public static boolean isLoginEnabled(Environment environment) {
        return Binder.get(environment)
                .bind("security.enable-login", Boolean.class)
                .orElse(Boolean.FALSE);
    }
}
