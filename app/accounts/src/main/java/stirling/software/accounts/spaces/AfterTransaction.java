package stirling.software.accounts.spaces;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Runs work once the current transaction has ended; both methods need one to be active. */
final class AfterTransaction {

    private AfterTransaction() {}

    static void committed(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        action.run();
                    }
                });
    }

    /** Also runs when the outcome is unknown, as after losing the database during the commit. */
    static void unlessRolledBack(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status != STATUS_ROLLED_BACK) {
                            action.run();
                        }
                    }
                });
    }
}
