package stirling.software.common.configuration;

import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

/** The exact opposite of {@link LoginEnabledCondition}, whatever spelling the setting uses. */
public class LoginDisabledCondition extends LoginEnabledCondition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        return !super.matches(context, metadata);
    }
}
