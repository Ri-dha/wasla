package iq.wasla.accounts;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import iq.wasla.IntegrationTest;
import iq.wasla.Signups;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** NFR-05: a client that is not a trusted proxy cannot dodge the per-address limit with X-Forwarded-For. */
@AutoConfigureMockMvc
class ClientAddressRateLimitIT extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AccountMailer mailer;

    @Test
    @DisplayName("NFR-05: changing X-Forwarded-For from an untrusted peer does not escape the sign-up limit")
    void spoofedForwardedForDoesNotEscapeTheSignUpLimit() throws Exception {
        String peer = "203.0.113.50";
        for (int i = 0; i < 10; i++) {
            mvc.perform(signup(peer, "198.51.100." + i)).andExpect(status().isCreated());
        }
        mvc.perform(signup(peer, "198.51.100.200"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("rate_limited"));
        // Also when the peer is in a private range: the test profile trusts no proxies at all.
        String privatePeer = "192.168.77.7";
        for (int i = 0; i < 10; i++) {
            mvc.perform(signup(privatePeer, "198.51.100." + i + ", 10.0.0.1")).andExpect(status().isCreated());
        }
        mvc.perform(signup(privatePeer, "8.8.8.8")).andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("NFR-05: changing X-Forwarded-For from an untrusted peer does not escape the login limit")
    void spoofedForwardedForDoesNotEscapeTheLoginLimit() throws Exception {
        String peer = "203.0.113.51";
        for (int i = 0; i < 30; i++) {
            mvc.perform(login(peer, "198.51.100." + i)).andExpect(status().isUnauthorized());
        }
        mvc.perform(login(peer, "198.51.100.200")).andExpect(status().isTooManyRequests());
    }

    private static RequestBuilder signup(String peer, String forwardedFor) {
        return Signups.signup("""
                {"email":"%s","password":"correct horse battery","role":"BRAND","displayName":"Test"}
                """.formatted(uniqueEmail()))
                .header("X-Forwarded-For", forwardedFor)
                .with(r -> {
                    r.setRemoteAddr(peer);
                    return r;
                });
    }

    /** A new email each time, so only the per-address limit can trip. */
    private static MockHttpServletRequestBuilder login(String peer, String forwardedFor) {
        return from(post("/api/v1/auth/login"), peer, forwardedFor).content("""
                {"email":"%s","password":"wrong-password"}
                """.formatted(uniqueEmail()));
    }

    private static MockHttpServletRequestBuilder from(MockHttpServletRequestBuilder request, String peer,
            String forwardedFor) {
        return request.contentType(MediaType.APPLICATION_JSON)
                .header("X-Forwarded-For", forwardedFor)
                .with(r -> {
                    r.setRemoteAddr(peer);
                    return r;
                });
    }

    private static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }
}
