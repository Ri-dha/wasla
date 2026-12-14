package iq.wasla.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** NFR-05: forwarded headers are believed only from a trusted proxy. */
class TrustedForwardedHeaderFilterTest {

    private final TrustedForwardedHeaderFilter filter = new TrustedForwardedHeaderFilter(
            new ClientAddressResolver(List.of("172.16.0.0/12")));

    @Test
    @DisplayName("NFR-05: from an untrusted peer the forwarded headers are stripped and nothing is rewritten")
    void untrustedPeerCannotSetAddressSchemeOrHost() throws Exception {
        HttpServletRequest seen = filter(request("203.0.113.7"));

        assertThat(seen.getRemoteAddr()).isEqualTo("203.0.113.7");
        assertThat(seen.getScheme()).isEqualTo("http");
        assertThat(seen.getServerName()).isEqualTo("localhost");
        assertThat(seen.getHeader("X-Forwarded-For")).isNull();
        assertThat(seen.getHeader("X-Forwarded-Host")).isNull();
    }

    @Test
    @DisplayName("NFR-05: from a trusted proxy scheme and host are applied and the remote address is the real client")
    void trustedProxySetsSchemeHostAndClientAddress() throws Exception {
        HttpServletRequest seen = filter(request("172.18.0.5"));

        assertThat(seen.getScheme()).isEqualTo("https");
        assertThat(seen.isSecure()).isTrue();
        assertThat(seen.getServerName()).isEqualTo("wasla.example");
        // Not 1.1.1.1, the left-most entry that Spring's own filter would pick.
        assertThat(seen.getRemoteAddr()).isEqualTo("198.51.100.23");
    }

    private static MockHttpServletRequest request(String peer) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/signup");
        request.setRemoteAddr(peer);
        request.addHeader("X-Forwarded-For", "1.1.1.1, 198.51.100.23, 172.18.0.2");
        request.addHeader("X-Forwarded-Proto", "https");
        request.addHeader("X-Forwarded-Host", "wasla.example");
        return request;
    }

    private HttpServletRequest filter(MockHttpServletRequest request) throws Exception {
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        return (HttpServletRequest) chain.getRequest();
    }
}
