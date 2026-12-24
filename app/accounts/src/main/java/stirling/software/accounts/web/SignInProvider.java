package stirling.software.accounts.web;

/**
 * An external provider offered on the sign-in screen.
 *
 * @param id the {@code provider} part of {@code /oauth2/authorization/{provider}}
 * @param label text for the button, shown as is
 */
public record SignInProvider(String id, String label) {}
