package stirling.software.accounts.core;

import java.util.Map;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.AccountEvent.Outcome;

/** Publishes {@link AccountEvent}s, filling in the client address from the current request. */
@Component
@ConditionalOnLogin
@RequiredArgsConstructor
public class AccountEvents {

    private final ApplicationEventPublisher publisher;
    private final CurrentAccount currentAccount;

    /** Publishes a success by the current account. */
    public void succeeded(String action, String target, Map<String, Object> details) {
        publish(currentActor(), action, target, Outcome.SUCCESS, details);
    }

    /** Publishes a failure by the current account. */
    public void failed(String action, String target, Map<String, Object> details) {
        publish(currentActor(), action, target, Outcome.FAILURE, details);
    }

    /** For an actor the security context does not know yet, as during sign-in. */
    public void publish(
            String actor,
            String action,
            String target,
            Outcome outcome,
            Map<String, Object> details) {
        publisher.publishEvent(
                new AccountEvent(actor, action, target, outcome, clientIp(), details));
    }

    private String currentActor() {
        return currentAccount
                .principal()
                .map(AccountPrincipal::username)
                .orElse(clientIp() == null ? AccountEvent.SYSTEM : AccountEvent.ANONYMOUS);
    }

    private static String clientIp() {
        return RequestContextHolder.getRequestAttributes()
                        instanceof ServletRequestAttributes attributes
                ? attributes.getRequest().getRemoteAddr()
                : null;
    }
}
