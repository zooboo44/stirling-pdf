package stirling.software.accounts.core;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.context.annotation.Conditional;

import stirling.software.common.configuration.LoginEnabledCondition;

/**
 * Registers a component only while {@code security.enableLogin} is true. Every component in this
 * module needs it: the application scans the whole module even when login is off, and a bean
 * without it would then look for a database that is not there.
 */
@Documented
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Conditional(LoginEnabledCondition.class)
public @interface ConditionalOnLogin {}
