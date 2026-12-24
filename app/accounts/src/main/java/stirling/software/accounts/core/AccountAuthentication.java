package stirling.software.accounts.core;

import java.util.ArrayList;
import java.util.List;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** The only kind of authentication this module accepts, whichever way the caller signed in. */
public class AccountAuthentication extends AbstractAuthenticationToken {

    private static final long serialVersionUID = 1L;

    public static final String ADMIN = "ADMIN";
    public static final String MEMBER = "MEMBER";

    /** Held instead of the usual roles until the account replaces a password set for it. */
    public static final String PASSWORD_CHANGE = "PASSWORD_CHANGE";

    /** Reaches the tools but nothing that manages accounts or spaces. */
    public static final String LOOPBACK = "LOOPBACK";

    private final AccountPrincipal principal;

    public AccountAuthentication(AccountPrincipal principal) {
        super(authorities(principal));
        this.principal = principal;
        setAuthenticated(true);
    }

    private static List<GrantedAuthority> authorities(AccountPrincipal principal) {
        List<String> roles = new ArrayList<>();
        if (principal.via() == AccountPrincipal.Via.LOOPBACK) {
            roles.add(LOOPBACK);
        } else if (principal.mustChangePassword()) {
            roles.add(PASSWORD_CHANGE);
        } else {
            roles.add(MEMBER);
            if (principal.role() == AccountRole.ADMIN) {
                roles.add(ADMIN);
            }
        }
        List<GrantedAuthority> authorities = new ArrayList<>();
        roles.forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
        return authorities;
    }

    @Override
    public AccountPrincipal getPrincipal() {
        return principal;
    }

    @Override
    public Object getCredentials() {
        return null;
    }
}
