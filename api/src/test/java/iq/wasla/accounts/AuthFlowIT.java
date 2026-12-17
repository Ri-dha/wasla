package iq.wasla.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;

import iq.wasla.IntegrationTest;
import iq.wasla.Signups;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.common.storage.StorageProperties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

import software.amazon.awssdk.services.s3.S3Client;

/** FR-01, FR-02, NFR-05: sign-up, login, sessions, email verification and password reset end to end. */
@AutoConfigureMockMvc
class AuthFlowIT extends IntegrationTest {

    private static final AtomicInteger IP = new AtomicInteger(1);

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AccountMailer mailer;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    UserRepository users;

    @Autowired
    S3Client s3;

    @Autowired
    StorageProperties storageProperties;

    @Test
    void brandSignsUpAndReadsOwnAccount() throws Exception {
        String email = uniqueEmail();
        MvcResult signup = mvc.perform(signup(signupBody(email, "BRAND")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role").value("BRAND"))
                .andExpect(jsonPath("$.user.emailVerified").value(false))
                .andExpect(jsonPath("$.user.reviewStatus").value("pending"))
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
        mvc.perform(signup(signupBody(email, "CREATOR"))).andExpect(status().isCreated());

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
        mvc.perform(signup(signupBody(email, "BRAND"))).andExpect(status().isCreated());
        mvc.perform(signup(signupBody(email.toUpperCase(), "CREATOR")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("email_taken"));
    }

    @Test
    void adminCannotBeChosenAtSignUp() throws Exception {
        mvc.perform(signup(signupBody(uniqueEmail(), "ADMIN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("role_not_allowed"));
    }

    @Test
    void invalidSignUpReportsFields() throws Exception {
        mvc.perform(signup("{\"email\":\"not-an-email\",\"password\":\"short\",\"role\":\"BRAND\",\"displayName\":\"\"}"))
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
        MvcResult signup = mvc.perform(signup(signupBody(uniqueEmail(), "CREATOR")))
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

    /**
     * FR-02, NFR-05: the refresh-token row is locked during rotation, so two refreshes that
     * arrive together with the same cookie cannot both succeed. The loser counts as a replay,
     * which also revokes the session the winner just received.
     */
    @Test
    void concurrentRefreshesWithTheSameCookieSucceedExactlyOnce() throws Exception {
        MvcResult signup = mvc.perform(signup(signupBody(uniqueEmail(), "BRAND")))
                .andExpect(status().isCreated()).andReturn();
        Cookie cookie = signup.getResponse().getCookie(AuthController.REFRESH_COOKIE);

        CyclicBarrier start = new CyclicBarrier(2);
        Callable<MvcResult> refresh = () -> {
            start.await(10, TimeUnit.SECONDS);
            return mvc.perform(post("/api/v1/auth/refresh").cookie(cookie)).andReturn();
        };
        List<MvcResult> results;
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<MvcResult> a = pool.submit(refresh);
            Future<MvcResult> b = pool.submit(refresh);
            results = List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }

        assertThat(results).extracting(r -> r.getResponse().getStatus()).containsExactlyInAnyOrder(200, 401);

        MvcResult winner = results.stream().filter(r -> r.getResponse().getStatus() == 200).findFirst().orElseThrow();
        Cookie rotated = winner.getResponse().getCookie(AuthController.REFRESH_COOKIE);
        mvc.perform(post("/api/v1/auth/refresh").cookie(rotated)).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevokesTheRefreshToken() throws Exception {
        MvcResult signup = mvc.perform(signup(signupBody(uniqueEmail(), "BRAND")))
                .andExpect(status().isCreated()).andReturn();
        Cookie cookie = signup.getResponse().getCookie(AuthController.REFRESH_COOKIE);

        mvc.perform(post("/api/v1/auth/logout").cookie(cookie)).andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/auth/refresh").cookie(cookie)).andExpect(status().isUnauthorized());
    }

    @Test
    void verificationLinkVerifiesTheEmailOnce() throws Exception {
        String email = uniqueEmail();
        MvcResult signup = mvc.perform(signup(signupBody(email, "CREATOR")))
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
            mvc.perform(signup(signupBody(uniqueEmail(), "BRAND"), ip))
                    .andExpect(status().isCreated());
        }
        mvc.perform(signup(signupBody(uniqueEmail(), "BRAND"), ip))
                .andExpect(status().isTooManyRequests());
    }

    /** FR-02, NFR-05: a reset link changes the password and signs out every session. */
    @Test
    void passwordResetReplacesThePasswordAndRevokesSessions() throws Exception {
        String email = uniqueEmail();
        MvcResult signup = mvc.perform(signup(signupBody(email, "BRAND")))
                .andExpect(status().isCreated()).andReturn();
        Cookie oldCookie = signup.getResponse().getCookie(AuthController.REFRESH_COOKIE);

        MvcResult forgot = mvc.perform(json(post("/api/v1/auth/forgot-password"), emailBody(email.toUpperCase())))
                .andExpect(status().isAccepted()).andReturn();
        assertThat(forgot.getResponse().getContentAsString()).isEmpty();
        String token = mailedResetToken();

        mvc.perform(json(post("/api/v1/auth/reset-password"), resetBody(token, "a brand new password")))
                .andExpect(status().isNoContent());

        mvc.perform(post("/api/v1/auth/refresh").cookie(oldCookie))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_session"));
        mvc.perform(json(post("/api/v1/auth/login"), loginBody(email, "correct horse battery")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_credentials"));
        mvc.perform(json(post("/api/v1/auth/login"), loginBody(email, "a brand new password")))
                .andExpect(status().isOk());
    }

    /** FR-02, NFR-05: the answer does not reveal whether an email has an account. */
    @Test
    void forgotPasswordForUnknownEmailGetsTheSameAnswerAndNoMail() throws Exception {
        MvcResult forgot = mvc.perform(json(post("/api/v1/auth/forgot-password"), emailBody(uniqueEmail())))
                .andExpect(status().isAccepted()).andReturn();

        assertThat(forgot.getResponse().getContentAsString()).isEmpty();
        verify(mailer, never()).sendPasswordReset(any(), any());
    }

    /** FR-02: a reset link works once. */
    @Test
    void passwordResetTokenWorksOnce() throws Exception {
        String email = uniqueEmail();
        mvc.perform(signup(signupBody(email, "CREATOR"))).andExpect(status().isCreated());
        mvc.perform(json(post("/api/v1/auth/forgot-password"), emailBody(email))).andExpect(status().isAccepted());
        String token = mailedResetToken();

        mvc.perform(json(post("/api/v1/auth/reset-password"), resetBody(token, "first new password")))
                .andExpect(status().isNoContent());
        mvc.perform(json(post("/api/v1/auth/reset-password"), resetBody(token, "second new password")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_token"));

        mvc.perform(json(post("/api/v1/auth/login"), loginBody(email, "second new password")))
                .andExpect(status().isUnauthorized());
        mvc.perform(json(post("/api/v1/auth/login"), loginBody(email, "first new password")))
                .andExpect(status().isOk());
    }

    /** FR-02: a reset link expires (after one hour), and an unknown token is refused the same way. */
    @Test
    void expiredOrUnknownPasswordResetTokenFails() throws Exception {
        String email = uniqueEmail();
        mvc.perform(signup(signupBody(email, "BRAND"))).andExpect(status().isCreated());
        mvc.perform(json(post("/api/v1/auth/forgot-password"), emailBody(email))).andExpect(status().isAccepted());
        String token = mailedResetToken();

        Integer minutesLeft = RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select round(extract(epoch from expires_at - now()) / 60) from password_reset_tokens where token_hash = ?",
                Integer.class, Tokens.hash(token)));
        assertThat(minutesLeft).isBetween(59, 60);
        RlsContext.asSystem(tx, () -> jdbc.update(
                "update password_reset_tokens set expires_at = now() - interval '1 second' where token_hash = ?",
                Tokens.hash(token)));

        mvc.perform(json(post("/api/v1/auth/reset-password"), resetBody(token, "a brand new password")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_token"));
        mvc.perform(json(post("/api/v1/auth/reset-password"), resetBody(Tokens.newToken(), "a brand new password")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_token"));
        mvc.perform(json(post("/api/v1/auth/login"), loginBody(email, "correct horse battery")))
                .andExpect(status().isOk());
    }

    /** FR-02: the new password follows the sign-up rule of 8 to 128 characters. */
    @Test
    void passwordResetRejectsAShortPassword() throws Exception {
        mvc.perform(json(post("/api/v1/auth/reset-password"), resetBody(Tokens.newToken(), "short")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.fields.password").exists());
    }

    /** FR-02: a suspended user gets no reset mail, and a link mailed before the suspension stops working. */
    @Test
    void suspendedUserCannotResetThePassword() throws Exception {
        String email = uniqueEmail();
        mvc.perform(signup(signupBody(email, "CREATOR"))).andExpect(status().isCreated());
        mvc.perform(json(post("/api/v1/auth/forgot-password"), emailBody(email))).andExpect(status().isAccepted());
        String token = mailedResetToken();

        RlsContext.asSystem(tx, () -> jdbc.update("update users set status = 'SUSPENDED' where email = ?", email));

        mvc.perform(json(post("/api/v1/auth/reset-password"), resetBody(token, "a brand new password")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_token"));
        mvc.perform(json(post("/api/v1/auth/forgot-password"), emailBody(email))).andExpect(status().isAccepted());
        // Still only the one mail from before the suspension.
        verify(mailer).sendPasswordReset(any(User.class), any());
    }

    /** NFR-05: forgot-password is limited per email, whether or not the email has an account. */
    @Test
    void forgotPasswordIsRateLimitedPerEmail() throws Exception {
        String email = uniqueEmail();
        for (int i = 0; i < 3; i++) {
            mvc.perform(json(post("/api/v1/auth/forgot-password"), emailBody(email))).andExpect(status().isAccepted());
        }
        mvc.perform(json(post("/api/v1/auth/forgot-password"), emailBody(email)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("rate_limited"));
    }

    /** NFR-05: forgot-password is limited per address. */
    @Test
    void forgotPasswordIsRateLimitedPerAddress() throws Exception {
        String ip = nextIp();
        for (int i = 0; i < 10; i++) {
            mvc.perform(json(post("/api/v1/auth/forgot-password"), emailBody(uniqueEmail()), ip))
                    .andExpect(status().isAccepted());
        }
        mvc.perform(json(post("/api/v1/auth/forgot-password"), emailBody(uniqueEmail()), ip))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("rate_limited"));
    }

    @Test
    @DisplayName("FR-02: sign-up without a document is rejected and creates no user")
    void signUpWithoutADocumentIsRejectedAndCreatesNoUser() throws Exception {
        String email = uniqueEmail();

        mvc.perform(Signups.withoutDocument(signupBody(email, "BRAND")).with(fromIp(nextIp())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("document_required"));
        mvc.perform(Signups.withoutDocument(signupBody(email, "BRAND"))
                        .file(new MockMultipartFile("document", "empty.pdf", "application/pdf", new byte[0]))
                        .with(fromIp(nextIp())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("document_required"));

        assertThat(userCount(email)).isZero();
    }

    @Test
    @DisplayName("FR-02: a new account is in review and its document is readable through /me/document")
    void signUpStartsInReviewAndTheDocumentIsReadable() throws Exception {
        MvcResult signup = mvc.perform(signup(signupBody(uniqueEmail(), "BRAND")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.reviewStatus").value("pending"))
                .andReturn();
        String userId = JsonPath.read(signup.getResponse().getContentAsString(), "$.user.id");

        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(signup)))
                .andExpect(jsonPath("$.reviewStatus").value("pending"));
        MvcResult document = mvc.perform(get("/api/v1/me/document").header(HttpHeaders.AUTHORIZATION, bearer(signup)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.userId").value(userId))
                .andExpect(jsonPath("$.kind").value("TRADE_LICENCE"))
                .andExpect(jsonPath("$.decision").value("pending"))
                .andExpect(jsonPath("$.note").value(nullValue()))
                .andExpect(jsonPath("$.uploadedAt").isNotEmpty())
                .andExpect(jsonPath("$.decidedAt").value(nullValue()))
                .andExpect(jsonPath("$.file.name").value("document.pdf"))
                .andExpect(jsonPath("$.file.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.file.size").value(Signups.PDF.length))
                .andReturn();
        String url = JsonPath.read(document.getResponse().getContentAsString(), "$.file.url");
        mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, bearer(signup)))
                .andExpect(status().isOk())
                .andExpect(content().bytes(Signups.PDF));

        MvcResult creator = mvc.perform(signup(signupBody(uniqueEmail(), "CREATOR")))
                .andExpect(status().isCreated()).andReturn();
        mvc.perform(get("/api/v1/me/document").header(HttpHeaders.AUTHORIZATION, bearer(creator)))
                .andExpect(jsonPath("$.kind").value("NATIONAL_ID"));
        // NFR-03: one user's token does not open another user's document.
        mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, bearer(creator))).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("FR-02: a document that is not a PDF, JPEG or PNG is rejected and creates no user")
    void wrongTypeDocumentIsRejectedAndCreatesNoUser() throws Exception {
        String email = uniqueEmail();
        int filesBefore = fileCount();

        mvc.perform(Signups.withoutDocument(signupBody(email, "CREATOR"))
                        .file(new MockMultipartFile("document", "id.png", "image/png",
                                "<html>not an image</html>".getBytes(StandardCharsets.US_ASCII)))
                        .with(fromIp(nextIp())))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("file_type_not_allowed"));

        assertThat(userCount(email)).isZero();
        assertThat(fileCount()).isEqualTo(filesBefore);
    }

    @Test
    @DisplayName("FR-02: a taken email stores no file and no object")
    void duplicateEmailLeavesNoFileBehind() throws Exception {
        String email = uniqueEmail();
        mvc.perform(signup(signupBody(email, "BRAND"))).andExpect(status().isCreated());
        int filesBefore = fileCount();
        int objectsBefore = objectCount();

        mvc.perform(signup(signupBody(email, "BRAND"))).andExpect(status().isConflict());

        assertThat(fileCount()).isEqualTo(filesBefore);
        assertThat(objectCount()).isEqualTo(objectsBefore);
        assertThat(userCount(email)).isOne();
    }

    @Test
    @DisplayName("FR-02: a document can be replaced only after a rejection, and that puts the account back in review")
    void documentIsReplacedAfterARejection() throws Exception {
        String email = uniqueEmail();
        MvcResult signup = mvc.perform(signup(signupBody(email, "CREATOR"))).andExpect(status().isCreated()).andReturn();
        String auth = bearer(signup);

        mvc.perform(replaceDocument(auth)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("document_already_submitted"));

        RlsContext.asSystem(tx, () -> {
            jdbc.update("update account_documents set decision = 'REJECTED', note = 'The photo is blurry', "
                    + "decided_at = now() where user_id = (select id from users where email = ?)", email);
            jdbc.update("update users set review_status = 'REJECTED' where email = ?", email);
        });
        mvc.perform(get("/api/v1/me/document").header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(jsonPath("$.decision").value("rejected"))
                .andExpect(jsonPath("$.note").value("The photo is blurry"))
                .andExpect(jsonPath("$.decidedAt").isNotEmpty());

        mvc.perform(multipart(HttpMethod.PUT, "/api/v1/me/document").header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("document_required"));
        mvc.perform(replaceDocument(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("NATIONAL_ID"))
                .andExpect(jsonPath("$.decision").value("pending"))
                .andExpect(jsonPath("$.note").value(nullValue()))
                .andExpect(jsonPath("$.file.contentType").value("image/png"));

        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(jsonPath("$.reviewStatus").value("pending"));
        mvc.perform(get("/api/v1/me/document").header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(jsonPath("$.decision").value("pending"));
        Integer history = RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select count(*) from account_documents where user_id = (select id from users where email = ?)",
                Integer.class, email));
        assertThat(history).isEqualTo(2);
        mvc.perform(replaceDocument(auth)).andExpect(status().isConflict());
    }

    @Test
    @DisplayName("FR-02: an account from before the review has no document and may send its first one")
    void accountWithoutADocumentSendsItsFirst() throws Exception {
        String email = uniqueEmail();
        RlsContext.asSystem(tx, () -> {
            User user = users.save(new User(email, "{noop}correct horse battery", UserRole.BRAND, "Old brand", UiLocale.en));
            user.review(ReviewStatus.APPROVED);
        });
        MvcResult login = mvc.perform(json(post("/api/v1/auth/login"), loginBody(email, "correct horse battery")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.reviewStatus").value("approved"))
                .andReturn();
        String auth = bearer(login);

        mvc.perform(get("/api/v1/me/document").header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("document_not_found"));
        mvc.perform(replaceDocument(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("TRADE_LICENCE"));
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(jsonPath("$.reviewStatus").value("pending"));
    }

    private static RequestBuilder replaceDocument(String auth) {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13, 'I', 'H', 'D', 'R'};
        return multipart(HttpMethod.PUT, "/api/v1/me/document")
                .file(new MockMultipartFile("document", "id.png", "image/png", png))
                .header(HttpHeaders.AUTHORIZATION, auth);
    }

    private int userCount(String email) {
        return RlsContext.asSystem(tx,
                () -> jdbc.queryForObject("select count(*) from users where email = ?", Integer.class, email));
    }

    private int fileCount() {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("select count(*) from files", Integer.class));
    }

    private int objectCount() {
        return s3.listObjectsV2Paginator(b -> b.bucket(storageProperties.bucket()).prefix("account_document/"))
                .contents().stream().mapToInt(o -> 1).sum();
    }

    /** The token from the one reset link mailed in this test. */
    private String mailedResetToken() {
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mailer).sendPasswordReset(any(User.class), link.capture());
        assertThat(link.getValue()).startsWith("http://localhost:3000/ar/reset-password?token=");
        return link.getValue().substring(link.getValue().indexOf("token=") + 6);
    }

    private static String emailBody(String email) {
        return """
                {"email":"%s"}
                """.formatted(email);
    }

    private static String resetBody(String token, String password) {
        return """
                {"token":"%s","password":"%s"}
                """.formatted(token, password);
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return json(request, body, nextIp());
    }

    /** Each request comes from its own address unless a test pins one, so limits do not leak between tests. */
    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body, String ip) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body).with(fromIp(ip));
    }

    private RequestBuilder signup(String body) {
        return signup(body, nextIp());
    }

    private RequestBuilder signup(String body, String ip) {
        return Signups.signup(body).with(fromIp(ip));
    }

    private static RequestPostProcessor fromIp(String ip) {
        return (MockHttpServletRequest r) -> {
            r.setRemoteAddr(ip);
            return r;
        };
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
