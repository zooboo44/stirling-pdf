package stirling.software.SPDF.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class MultipartUploadFilterTest {

    private static final String FORM = "multipart/form-data; boundary=x";

    @ParameterizedTest
    @CsvSource({
        "GET, /, 415",
        "GET, /api/v1/accounts/status, 415",
        "HEAD, /api/v1/info/status, 415",
        "MADEUP, /api/v1/general/rotate-pdf, 415",
        "POST, /login/oauth2/code/acme, 415",
        "POST, /oauth2/authorization/acme, 415",
        "POST, /login/%6fauth2/code/acme, 415",
        "POST, /api/v1/general/rotate-pdf, 200",
        "PUT, /api/v1/anything, 200",
    })
    void acceptsUploadsOnlyWhereTheApiTakesThem(String method, String path, int status)
            throws Exception {
        assertThat(answer(method, path, FORM)).isEqualTo(status);
        assertThat(answer(method, path, " Multipart/Mixed")).isEqualTo(status);
        assertThat(answer(method, path, "application/json")).isEqualTo(200);
        assertThat(answer(method, path, null)).isEqualTo(200);
    }

    private static int answer(String method, String path, String type) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setContentType(type);
        MockHttpServletResponse response = new MockHttpServletResponse();
        new MultipartUploadFilter().doFilter(request, response, new MockFilterChain());
        return response.getStatus();
    }
}
