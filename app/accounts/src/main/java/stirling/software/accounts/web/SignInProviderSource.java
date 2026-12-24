package stirling.software.accounts.web;

import java.util.List;

/** Beans of this type contribute the providers listed by {@code GET /api/v1/accounts/status}. */
@FunctionalInterface
public interface SignInProviderSource {

    /** Called for every status request, without a signed-in user, so it must be cheap. */
    List<SignInProvider> providers();
}
