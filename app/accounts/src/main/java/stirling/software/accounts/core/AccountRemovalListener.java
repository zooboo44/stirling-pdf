package stirling.software.accounts.core;

/**
 * Lets another package settle what an account leaves behind, such as spaces it alone owns. Runs in
 * the deleting transaction, before the account's keys, identities and space memberships go; throw
 * {@link AccountProblem} to refuse the deletion.
 */
public interface AccountRemovalListener {

    void beforeRemoval(Account account);
}
