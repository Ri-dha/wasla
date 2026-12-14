package iq.wasla.accounts;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import iq.wasla.IntegrationTest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * NFR-05 behind the production request path (browser, reverse proxy, Next.js, API): each
 * browser has its own sign-up limit, and the entries a browser adds to X-Forwarded-For itself
 * do not give it a new one.
 */
@AutoConfigureMockMvc
@TestPropertySource(properties = "wasla.security.trusted-proxies=172.16.0.0/12,127.0.0.0/8")
class TrustedProxyRateLimitIT extends IntegrationTest {

    private static final String NEXT_JS = "172.18.0.5";
    private static final String REVERSE_PROXY = "172.18.0.2";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AccountMailer mailer;

    @Test
    @DisplayName("NFR-05: behind trusted proxies the limit is per browser, and spoofed left-most entries do not escape it")
    void limitIsPerRealClientBehindTrustedProxies() throws Exception {
        String attacker = "198.51.100.66";
        for (int i = 0; i < 10; i++) {
            // The attacker sends its own X-Forwarded-For; the reverse proxy appends the real address.
            mvc.perform(signup("9.9.9." + i + ", 10.0.0." + i + ", " + attacker + ", " + REVERSE_PROXY))
                    .andExpect(status().isCreated());
        }
        mvc.perform(signup("1.2.3.4, " + attacker + ", " + REVERSE_PROXY)).andExpect(status().isTooManyRequests());

        // Another browser behind the same proxies is not affected (no single shared bucket).
        mvc.perform(signup("198.51.100.67, " + REVERSE_PROXY)).andExpect(status().isCreated());
    }

    private static MockHttpServletRequestBuilder signup(String forwardedFor) {
        return post("/api/v1/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Forwarded-For", forwardedFor)
                .header("X-Forwarded-Proto", "https")
                .with(r -> {
                    r.setRemoteAddr(NEXT_JS);
                    return r;
                })
                .content("""
                        {"email":"user-%s@example.com","password":"correct horse battery","role":"BRAND","displayName":"Test"}
                        """.formatted(UUID.randomUUID()));
    }
}
