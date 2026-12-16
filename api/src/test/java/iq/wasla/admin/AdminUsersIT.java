package iq.wasla.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;

import iq.wasla.IntegrationTest;
import iq.wasla.Signups;
import iq.wasla.accounts.AccountMailer;
import iq.wasla.accounts.UiLocale;
import iq.wasla.accounts.User;
import iq.wasla.accounts.UserRepository;
import iq.wasla.accounts.UserRole;
import iq.wasla.common.audit.AuditLog;
import iq.wasla.common.audit.AuditLogRepository;
import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

/** FR-04, FR-02, FR-03, NFR-03: the admin's users page, account review and suspension, end to end. */
@AutoConfigureMockMvc
class AdminUsersIT extends IntegrationTest {

    private static final String PASSWORD = "correct horse battery";
    private static final AtomicInteger IP = new AtomicInteger(1);

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AccountMailer mailer;

    @Autowired
    UserRepository users;

    @Autowired
    AuditLogRepository auditRows;

    @Autowired
    JwtEncoder jwtEncoder;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    User admin;
    String adminAuth;

    /** A signed-up account: it has a pending document, as every new account does. */
    record Account(String id, String email, String auth, Cookie refreshCookie) {
    }

    @BeforeEach
    void createAdmin() {
        admin = RlsContext.asSystem(tx, () -> users.save(new User("admin-" + UUID.randomUUID() + "@example.com",
                "{noop}" + PASSWORD, UserRole.ADMIN, "Admin", UiLocale.en)));
        adminAuth = bearer(admin.getId(), "ADMIN");
    }

    @Test
    @DisplayName("FR-03: a brand or creator gets 403 on every admin endpoint, an anonymous request 401")
    void nonAdminIsForbiddenEverywhere() throws Exception {
        Account brand = signUp("BRAND", "Brand", "ar");
        Account creator = signUp("CREATOR", "Creator", "ar");
        String target = "/api/v1/admin/users/" + creator.id();
        List<MockHttpServletRequestBuilder> requests = List.of(
                get("/api/v1/admin/users"),
                get(target),
                post(target + "/document/approve"),
                post(target + "/document/reject").contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"No\"}"),
                post(target + "/suspend"),
                post(target + "/lift-suspension"));

        for (String auth : List.of(brand.auth(), creator.auth())) {
            for (MockHttpServletRequestBuilder request : requests) {
                mvc.perform(request.header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isForbidden());
            }
        }
        mvc.perform(get("/api/v1/admin/users")).andExpect(status().isUnauthorized());
        mvc.perform(post(target + "/suspend")).andExpect(status().isUnauthorized());

        mvc.perform(get(target).header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(jsonPath("$.user.status").value("active"))
                .andExpect(jsonPath("$.user.reviewStatus").value("pending"));
        verify(mailer, never()).sendDocumentApproved(any(), any());
        verify(mailer, never()).sendDocumentRejected(any(), any(), any());
    }

    @Test
    @DisplayName("FR-04: the list filters by role and status, searches name and email, pages, and puts accounts to review first")
    void listFiltersSearchesPagesAndOrders() throws Exception {
        String marker = "zq" + UUID.randomUUID().toString().substring(0, 8);
        Account a = signUp("BRAND", "Alpha " + marker, "ar");
        Account b = signUp("CREATOR", "Beta " + marker.toUpperCase(), "en");
        Account c = signUp("CREATOR", "Gamma " + marker, "ckb");
        Account d = signUp("BRAND", "Delta " + marker, "ar");
        adminPost(b, "/document/approve").andExpect(status().isOk());
        adminPost(d, "/suspend").andExpect(status().isOk());

        // Waiting for review first (newest first), then the rest.
        list("text=" + marker)
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.pageSize").value(6))
                .andExpect(jsonPath("$.pageCount").value(1))
                .andExpect(jsonPath("$.items[*].user.id", contains(d.id(), c.id(), a.id(), b.id())))
                .andExpect(jsonPath("$.items[0].user.email").value(d.email()))
                .andExpect(jsonPath("$.items[0].user.displayName").value("Delta " + marker))
                .andExpect(jsonPath("$.items[0].user.role").value("BRAND"))
                .andExpect(jsonPath("$.items[0].user.status").value("suspended"))
                .andExpect(jsonPath("$.items[0].user.reviewStatus").value("pending"))
                .andExpect(jsonPath("$.items[0].user.emailVerified").value(false))
                .andExpect(jsonPath("$.items[0].user.locale").value("ar"))
                .andExpect(jsonPath("$.items[0].user.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.items[0].name").value("Delta " + marker))
                .andExpect(jsonPath("$.items[0].image").value(nullValue()))
                .andExpect(jsonPath("$.items[0].hasConnectedAccount").value(nullValue()))
                .andExpect(jsonPath("$.items[0].document.kind").value("TRADE_LICENCE"))
                .andExpect(jsonPath("$.items[0].document.decision").value("pending"))
                .andExpect(jsonPath("$.items[0].document.userId").value(d.id()))
                .andExpect(jsonPath("$.items[0].document.file.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.items[3].document.decision").value("approved"))
                .andExpect(jsonPath("$.items[3].document.kind").value("NATIONAL_ID"));

        list("text=" + marker + "&role=CREATOR").andExpect(jsonPath("$.items[*].user.id", contains(c.id(), b.id())));
        list("text=" + marker + "&status=needs_review")
                .andExpect(jsonPath("$.items[*].user.id", contains(d.id(), c.id(), a.id())));
        list("text=" + marker + "&status=suspended").andExpect(jsonPath("$.items[*].user.id", contains(d.id())));
        list("text=" + marker + "&status=active")
                .andExpect(jsonPath("$.items[*].user.id", contains(c.id(), a.id(), b.id())));
        list("text=" + marker + "&role=BRAND&status=active").andExpect(jsonPath("$.items[*].user.id", contains(a.id())));

        list("text=" + marker + "&page=2&pageSize=3")
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.pageSize").value(3))
                .andExpect(jsonPath("$.pageCount").value(2))
                .andExpect(jsonPath("$.items[*].user.id", contains(b.id())));
        list("text=" + marker + "&page=9").andExpect(jsonPath("$.total").value(4)).andExpect(jsonPath("$.items").isEmpty());
        list("text=" + marker + "&pageSize=1000").andExpect(jsonPath("$.pageSize").value(100));

        // By email, in any case; and the pattern characters are taken literally.
        list("text=" + a.email().toUpperCase()).andExpect(jsonPath("$.items[*].user.id", contains(a.id())));
        list("text=_" + marker).andExpect(jsonPath("$.total").value(0));
        list("text=%25" + marker).andExpect(jsonPath("$.total").value(0));
        list("text=a%25" + marker).andExpect(jsonPath("$.total").value(0));

        mvc.perform(get("/api/v1/admin/users?status=deleted").header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"));
        mvc.perform(get("/api/v1/admin/users").header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pageSize").value(6));
    }

    @Test
    @DisplayName("FR-04, NFR-03: the admin reads one user and the bytes of their document; an unknown user is 404")
    void adminReadsOneUserAndTheDocument() throws Exception {
        Account creator = signUp("CREATOR", "Reader", "ar");

        MvcResult row = mvc.perform(get("/api/v1/admin/users/" + creator.id()).header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.id").value(creator.id()))
                .andExpect(jsonPath("$.name").value("Reader"))
                .andExpect(jsonPath("$.document.kind").value("NATIONAL_ID"))
                .andReturn();
        String url = JsonPath.read(row.getResponse().getContentAsString(), "$.document.file.url");
        mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isOk())
                .andExpect(content().bytes(Signups.PDF));

        mvc.perform(get("/api/v1/admin/users/" + admin.getId()).header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(jsonPath("$.user.role").value("ADMIN"))
                .andExpect(jsonPath("$.user.reviewStatus").value("approved"))
                .andExpect(jsonPath("$.document").value(nullValue()));
        for (String id : List.of(UUID.randomUUID().toString(), "not-a-uuid")) {
            mvc.perform(get("/api/v1/admin/users/" + id).header(HttpHeaders.AUTHORIZATION, adminAuth))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("user_not_found"));
        }
        adminPost(new Account(UUID.randomUUID().toString(), "", "", null), "/document/approve")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("user_not_found"));
    }

    @Test
    @DisplayName("FR-02, FR-04: approving sets the document and the account to approved, audits both and emails the user")
    void approve() throws Exception {
        Account brand = signUp("BRAND", "Approved brand", "ar");

        MvcResult approved = adminPost(brand, "/document/approve")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.reviewStatus").value("approved"))
                .andExpect(jsonPath("$.document.decision").value("approved"))
                .andExpect(jsonPath("$.document.note").value(nullValue()))
                .andExpect(jsonPath("$.document.decidedAt").isNotEmpty())
                .andExpect(jsonPath("$.document.decidedByUserId").value(admin.getId().toString()))
                .andReturn();
        String documentId = JsonPath.read(approved.getResponse().getContentAsString(), "$.document.id");

        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.reviewStatus").value("approved"));
        mvc.perform(get("/api/v1/me/document").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.decision").value("approved"))
                .andExpect(jsonPath("$.decidedByUserId").value(nullValue()));
        verify(mailer).sendDocumentApproved(argThat(u -> u.getId().toString().equals(brand.id())),
                eq("http://localhost:3000/ar/dashboard"));

        assertThat(audit("user", brand.id())).singleElement().satisfies(row -> {
            assertThat(row.getActorId()).isEqualTo(admin.getId());
            assertThat(row.getAction()).isEqualTo("review_status_changed");
            assertThat(row.getFromState()).isEqualTo("PENDING");
            assertThat(row.getToState()).isEqualTo("APPROVED");
        });
        assertThat(audit("account_document", documentId)).extracting(AuditLog::getAction, AuditLog::getToState)
                .containsExactly(tuple("submitted", "PENDING"),
                        tuple("approved", "APPROVED"));

        adminPost(brand, "/document/approve")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("invalid_state"));
        adminPost(brand, "/document/reject", "{\"note\":\"Too late\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("invalid_state"));
        verify(mailer, times(1)).sendDocumentApproved(any(), any());
        verify(mailer, never()).sendDocumentRejected(any(), any(), any());
    }

    @Test
    @DisplayName("FR-02, FR-04: rejecting needs a note, emails it, and the user's new document comes back for review")
    void rejectNeedsANote() throws Exception {
        Account creator = signUp("CREATOR", "Rejected creator", "en");

        for (String body : new String[] {null, "{}", "{\"note\":\"   \"}"}) {
            adminPost(creator, "/document/reject", body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("note_required"));
        }
        adminPost(creator, "/document/reject", "{\"note\":\"" + "x".repeat(1001) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("note_too_long"));
        verify(mailer, never()).sendDocumentRejected(any(), any(), any());

        adminPost(creator, "/document/reject", "{\"note\":\"  The photo is blurry.  \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.reviewStatus").value("rejected"))
                .andExpect(jsonPath("$.document.decision").value("rejected"))
                .andExpect(jsonPath("$.document.note").value("The photo is blurry."))
                .andExpect(jsonPath("$.document.decidedByUserId").value(admin.getId().toString()));
        verify(mailer).sendDocumentRejected(argThat(u -> u.getId().toString().equals(creator.id())),
                eq("The photo is blurry."), eq("http://localhost:3000/en/profile"));
        assertThat(audit("user", creator.id())).extracting(AuditLog::getFromState, AuditLog::getToState)
                .containsExactly(tuple("PENDING", "REJECTED"));

        mvc.perform(get("/api/v1/me/document").header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$.decision").value("rejected"))
                .andExpect(jsonPath("$.note").value("The photo is blurry."));
        adminPost(creator, "/document/approve").andExpect(status().isConflict());

        mvc.perform(multipart(HttpMethod.PUT, "/api/v1/me/document").file(Signups.document())
                        .header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(status().isOk());
        list("status=needs_review&text=" + creator.email()).andExpect(jsonPath("$.total").value(1));
        adminPost(creator, "/document/approve")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.reviewStatus").value("approved"))
                .andExpect(jsonPath("$.document.note").value(nullValue()));
        assertThat(audit("user", creator.id())).extracting(AuditLog::getToState)
                .containsExactly("REJECTED", "PENDING", "APPROVED");
    }

    @Test
    @DisplayName("FR-04: a suspended user cannot log in or refresh; lifting the suspension lets them log in again")
    void suspendThenLift() throws Exception {
        Account brand = signUp("BRAND", "Suspended brand", "ar");
        login(brand.email()).andExpect(status().isOk());

        adminPost(brand, "/suspend")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.status").value("suspended"));

        login(brand.email()).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("account_suspended"));
        mvc.perform(post("/api/v1/auth/refresh").cookie(brand.refreshCookie()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_session"));
        Integer liveTokens = RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select count(*) from refresh_tokens where user_id = ?::uuid and revoked_at is null",
                Integer.class, brand.id()));
        assertThat(liveTokens).isZero();

        // Suspending twice changes nothing and writes no second audit row.
        adminPost(brand, "/suspend").andExpect(status().isOk());
        assertThat(audit("user", brand.id())).singleElement().satisfies(row -> {
            assertThat(row.getActorId()).isEqualTo(admin.getId());
            assertThat(row.getAction()).isEqualTo("suspended");
            assertThat(row.getFromState()).isEqualTo("ACTIVE");
            assertThat(row.getToState()).isEqualTo("SUSPENDED");
        });

        adminPost(brand, "/lift-suspension")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.status").value("active"));
        login(brand.email()).andExpect(status().isOk());
        assertThat(audit("user", brand.id())).extracting(AuditLog::getAction)
                .containsExactly("suspended", "suspension_lifted");

        adminPost(new Account(UUID.randomUUID().toString(), "", "", null), "/suspend")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("user_not_found"));
    }

    @Test
    @DisplayName("FR-04: an admin cannot suspend themselves or another admin")
    void cannotSuspendSelfOrAnotherAdmin() throws Exception {
        User other = RlsContext.asSystem(tx, () -> users.save(new User("admin-" + UUID.randomUUID() + "@example.com",
                "{noop}" + PASSWORD, UserRole.ADMIN, "Other admin", UiLocale.en)));

        for (UUID id : List.of(admin.getId(), other.getId())) {
            mvc.perform(post("/api/v1/admin/users/" + id + "/suspend").header(HttpHeaders.AUTHORIZATION, adminAuth))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("not_allowed"));
            assertThat(audit("user", id.toString())).isEmpty();
        }
        login(other.getEmail()).andExpect(status().isOk());
    }

    private ResultActions list(String query) throws Exception {
        return mvc.perform(get("/api/v1/admin/users?" + query).header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isOk());
    }

    private ResultActions adminPost(Account account, String action) throws Exception {
        return adminPost(account, action, null);
    }

    private ResultActions adminPost(Account account, String action, String body)
            throws Exception {
        MockHttpServletRequestBuilder request = post("/api/v1/admin/users/" + account.id() + action)
                .header(HttpHeaders.AUTHORIZATION, adminAuth);
        return mvc.perform(body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions login(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).with(fromNewAddress())
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)));
    }

    private Account signUp(String role, String name, String locale) throws Exception {
        String email = "user-" + UUID.randomUUID() + "@example.com";
        MvcResult result = mvc.perform(Signups.signup("""
                        {"email":"%s","password":"%s","role":"%s","displayName":"%s","locale":"%s"}
                        """.formatted(email, PASSWORD, role, name, locale)).with(fromNewAddress()))
                .andExpect(status().isCreated()).andReturn();
        String body = result.getResponse().getContentAsString();
        return new Account(JsonPath.read(body, "$.user.id"), email, "Bearer " + JsonPath.read(body, "$.accessToken"),
                result.getResponse().getCookie("wasla_refresh"));
    }

    private List<AuditLog> audit(String entityType, String entityId) {
        return RlsContext.asSystem(tx,
                () -> auditRows.findByEntityTypeAndEntityIdOrderByCreatedAtAsc(entityType, UUID.fromString(entityId)));
    }

    // Each request from its own address, so the per-address limits of other tests are not touched.
    private static RequestPostProcessor fromNewAddress() {
        int n = IP.getAndIncrement();
        return request -> {
            request.setRemoteAddr("10.77.%d.%d".formatted((n >> 8) & 255, n & 255));
            return request;
        };
    }

    private String bearer(UUID userId, String role) {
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
}
