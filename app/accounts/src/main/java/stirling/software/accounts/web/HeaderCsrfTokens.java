package stirling.software.accounts.web;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Takes the token from its header only. The usual fallback to a form field makes the server store a
 * whole multipart upload on disk to look for it, before it knows who is sending.
 */
class HeaderCsrfTokens extends CsrfTokenRequestAttributeHandler {

    HeaderCsrfTokens() {
        // Loads the token for every request, so that a first visit already receives the cookie.
        setCsrfRequestAttributeName(null);
    }

    @Override
    public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken token) {
        return request.getHeader(token.getHeaderName());
    }
}
