package iq.wasla.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;

import iq.wasla.IntegrationTest;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** FR-01, FR-02, NFR-05: sign-up, login, sessions and email verification end to end. */
@AutoConfigureMockMvc
class AuthFlowIT extends IntegrationTest {

    private static final AtomicInteger IP = new AtomicInteger(1);

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AccountMailer mailer;

    @Test
    void brandSignsUpAndReadsOwnAccount() throws Exception {
        String email = uniqueEmail();
        MvcResult signup = mvc.perform(json(post("/api/v1/auth/signup"), signupBody(email, "BRAND")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role").value("BRAND"))
                .andExpect(jsonPath("$.user.emailVerified").value(false))
                .andExpect(jsonPath("$.user.locale").value("ar"))
                .andReturn();
        assertRefreshCookie(signup);

        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(signup)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("BRAND"));
    }

    @Test
    void creatorLogsInWithEmailInAnyCase() throws Exception {
        String email = uniqueEmail();
        mvc.perform(json(post("/api/v1/auth/signup"), signupBody(email, "CREATOR"))).andExpect(status().isCreated());

        mvc.perform(json(post("/api/v1/auth/login"), loginBody(email.toUpperCase(), "wrong-password")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_credentials"));

        mvc.perform(json(post("/api/v1/auth/login"), loginBody(email.toUpperCase(), "correct horse battery")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("CREATOR"));
    }

    @Test
    void unknownEmailGetsTheSameAnswerAsWrongPassword() throws Exception {
        mvc.perform(json(post("/api/v1/auth/login"), loginBody(uniqueEmail(), "whatever-password")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_credentials"));
    }

    @Test
    void duplicateEmailIsRejected() throws Exception {
        String email = uniqueEmail();
        mvc.perform(json(post("/api/v1/auth/signup"), signupBody(email, "BRAND"))).andExpect(status().isCreated());
        mvc.perform(json(post("/api/v1/auth/signup"), signupBody(email.toUpperCase(), "CREATOR")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("email_taken"));
    }

    @Test
    void adminCannotBeChosenAtSignUp() throws Exception {
        mvc.perform(json(post("/api/v1/auth/signup"), signupBody(uniqueEmail(), "ADMIN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("role_not_allowed"));
    }

    @Test
    void invalidSignUpReportsFields() throws Exception {
        mvc.perform(json(post("/api/v1/auth/signup"),
                        "{\"email\":\"not-an-email\",\"password\":\"short\",\"role\":\"BRAND\",\"displayName\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.fields.email").exists())
                .andExpect(jsonPath("$.fields.password").exists())
                .andExpect(jsonPath("$.fields.displayName").exists());
    }

    @Test
    void meNeedsAnAccessToken() throws Exception {
        mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshRotatesAndReuseRevokesEverySession() throws Exception {
        MvcResult signup = mvc.perform(json(post("/api/v1/auth/signup"), signupBody(uniqueEmail(), "CREATOR")))
                .andExpect(status().isCreated()).andReturn();
        Cookie first = signup.getResponse().getCookie(AuthController.REFRESH_COOKIE);

        MvcResult refreshed = mvc.perform(post("/api/v1/auth/refresh").cookie(first))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        Cookie second = refreshed.getResponse().getCookie(AuthController.REFRESH_COOKIE);
        assertThat(second.getValue()).isNotEqualTo(first.getValue());

        // Replaying the rotated token looks like theft: it fails and revokes the live token too.
        mvc.perform(post("/api/v1/auth/refresh").cookie(first))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_session"));
        mvc.perform(post("/api/v1/auth/refresh").cookie(second)).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevokesTheRefreshToken() throws Exception {
        MvcResult signup = mvc.perform(json(post("/api/v1/auth/signup"), signupBody(uniqueEmail(), "BRAND")))
                .andExpect(status().isCreated()).andReturn();
        Cookie cookie = signup.getResponse().getCookie(AuthController.REFRESH_COOKIE);

        mvc.perform(post("/api/v1/auth/logout").cookie(cookie)).andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/auth/refresh").cookie(cookie)).andExpect(status().isUnauthorized());
    }

    @Test
    void verificationLinkVerifiesTheEmailOnce() throws Exception {
        String email = uniqueEmail();
        MvcResult signup = mvc.perform(json(post("/api/v1/auth/signup"), signupBody(email, "CREATOR")))
                .andExpect(status().isCreated()).andReturn();

        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mailer).sendEmailVerification(any(User.class), link.capture());
        assertThat(link.getValue()).startsWith("http://localhost:3000/ar/verify-email?token=");
        String token = link.getValue().substring(link.getValue().indexOf("token=") + 6);

        mvc.perform(json(post("/api/v1/auth/verify-email"), "{\"token\":\"" + token + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true));
        mvc.perform(json(post("/api/v1/auth/verify-email"), "{\"token\":\"" + token + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_token"));

        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(signup)))
                .andExpect(jsonPath("$.emailVerified").value(true));
        mvc.perform(post("/api/v1/auth/resend-verification").header(HttpHeaders.AUTHORIZATION, bearer(signup)))
                .andExpect(status().isConflict());
    }

    @Test
    void loginIsRateLimitedPerEmail() throws Exception {
        String email = uniqueEmail();
        for (int i = 0; i < 10; i++) {
            mvc.perform(json(post("/api/v1/auth/login"), loginBody(email, "wrong-password")))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(json(post("/api/v1/auth/login"), loginBody(email, "wrong-password")))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("rate_limited"));
    }

    @Test
    void signUpIsRateLimitedPerAddress() throws Exception {
        String ip = nextIp();
        for (int i = 0; i < 10; i++) {
            mvc.perform(json(post("/api/v1/auth/signup"), signupBody(uniqueEmail(), "BRAND"), ip))
                    .andExpect(status().isCreated());
        }
        mvc.perform(json(post("/api/v1/auth/signup"), signupBody(uniqueEmail(), "BRAND"), ip))
                .andExpect(status().isTooManyRequests());
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return json(request, body, nextIp());
    }

    /** Each request comes from its own address unless a test pins one, so limits do not leak between tests. */
    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body, String ip) {
        RequestPostProcessor fromIp = (MockHttpServletRequest r) -> {
            r.setRemoteAddr(ip);
            return r;
        };
        return request.contentType(MediaType.APPLICATION_JSON).content(body).with(fromIp);
    }

    private static String nextIp() {
        int n = IP.getAndIncrement();
        return "10.%d.%d.%d".formatted((n >> 16) & 255, (n >> 8) & 255, n & 255);
    }

    private static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    private static String signupBody(String email, String role) {
        return """
                {"email":"%s","password":"correct horse battery","role":"%s","displayName":"Test %s"}
                """.formatted(email, role, role);
    }

    private static String loginBody(String email, String password) {
        return """
                {"email":"%s","password":"%s"}
                """.formatted(email, password);
    }

    private static String bearer(MvcResult result) throws Exception {
        return "Bearer " + JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private static void assertRefreshCookie(MvcResult result) {
        String header = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(header).contains(AuthController.REFRESH_COOKIE + "=")
                .contains("HttpOnly")
                .contains("SameSite=Strict")
                .contains("Path=/api/v1/auth");
    }
}
