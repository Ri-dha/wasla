package iq.wasla.profiles;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.IntegrationTest;
import iq.wasla.Signups;
import iq.wasla.accounts.AccountMailer;
import iq.wasla.common.rls.RlsContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

/** Accounts made through the real sign-up, for the creator profile tests. */
@AutoConfigureMockMvc
abstract class CreatorIntegrationTest extends IntegrationTest {

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13, 'I', 'H', 'D', 'R'};
    private static final AtomicInteger IP = new AtomicInteger(1);

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AccountMailer mailer;

    @Autowired
    JwtEncoder jwtEncoder;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    record Account(String id, String email, String auth) {
    }

    Account signUp(String role, String name) throws Exception {
        String email = "profile-" + UUID.randomUUID() + "@example.com";
        MvcResult result = mvc.perform(Signups.signup("""
                        {"email":"%s","password":"correct horse battery","role":"%s","displayName":"%s","locale":"en"}
                        """.formatted(email, role, name)).with(fromNewAddress()))
                .andExpect(status().isCreated()).andReturn();
        String body = result.getResponse().getContentAsString();
        return new Account(JsonPath.read(body, "$.user.id"), email, "Bearer " + JsonPath.read(body, "$.accessToken"));
    }

    Account approved(String role, String name) throws Exception {
        Account account = signUp(role, name);
        review(account, "APPROVED");
        return account;
    }

    void review(Account account, String reviewStatus) {
        asSystem("update users set review_status = ? where id = ?::uuid", reviewStatus, account.id());
    }

    void setStatus(Account account, String status) {
        asSystem("update users set status = ? where id = ?::uuid", status, account.id());
    }

    String adminAuth() {
        UUID id = RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "insert into users (email, role, display_name, review_status) values (?, 'ADMIN', 'Admin', 'APPROVED') returning id",
                UUID.class, "admin-" + UUID.randomUUID() + "@example.com"));
        return bearer(id, "ADMIN");
    }

    String handleOf(Account account) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select public_handle from creator_profiles where user_id = ?::uuid", String.class, account.id()));
    }

    String profileIdOf(Account account) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select id::text from creator_profiles where user_id = ?::uuid", String.class, account.id()));
    }

    String upload(Account owner, String purpose) throws Exception {
        MvcResult result = mvc.perform(multipart("/api/v1/files")
                        .file(new MockMultipartFile("file", "photo.png", "image/png", PNG))
                        .param("purpose", purpose)
                        .header(HttpHeaders.AUTHORIZATION, owner.auth()))
                .andExpect(status().isCreated()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    void asSystem(String sql, Object... args) {
        RlsContext.asSystem(tx, () -> jdbc.update(sql, args));
    }

    String bearer(UUID userId, String role) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(userId.toString())
                .claim("role", role)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .build();
        return "Bearer " + jwtEncoder.encode(
                JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    // Each sign-up from its own address, so the per-address limit is never reached.
    private static RequestPostProcessor fromNewAddress() {
        int n = IP.getAndIncrement();
        return request -> {
            request.setRemoteAddr("10.91.%d.%d".formatted((n >> 8) & 255, n & 255));
            return request;
        };
    }
}
