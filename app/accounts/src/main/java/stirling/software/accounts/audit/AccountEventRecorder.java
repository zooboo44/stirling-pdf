package stirling.software.accounts.audit;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.ConditionalOnLogin;

/** Records changes once they are committed. */
@Component
@ConditionalOnLogin
@RequiredArgsConstructor
class AccountEventRecorder {

    private final AuditLog auditLog;

    @TransactionalEventListener(fallbackExecution = true)
    void record(AccountEvent event) {
        auditLog.addAccountEvent(event);
    }

    /** A refusal happened even though the transaction it was raised in left no trace. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_ROLLBACK)
    void recordRefusal(AccountEvent event) {
        if (event.outcome() == AccountEvent.Outcome.FAILURE) {
            auditLog.addAccountEvent(event);
        }
    }
}
