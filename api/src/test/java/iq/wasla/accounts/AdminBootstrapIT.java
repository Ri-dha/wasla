package iq.wasla.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import iq.wasla.IntegrationTest;
import iq.wasla.accounts.AdminBootstrap.Outcome;
import iq.wasla.common.audit.AuditLog;
import iq.wasla.common.audit.AuditLogRepository;
import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/** FR-04: the first admin comes from WASLA_ADMIN_EMAIL (NFR-04), is created once, and has no password. */
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class AdminBootstrapIT extends IntegrationTest {

    @Autowired
    AdminBootstrap unconfigured;

    @Autowired
    UserRepository users;

    @Autowired
    AuditLogService audit;

    @Autowired
    AuditLogRepository auditRows;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    Clock clock;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AccountMailer mailer;

    @BeforeEach
    void noAdminExists() {
        // The database is shared with the other integration tests, which are done with their admins.
        RlsContext.asSystem(tx, () -> {
            jdbc.update("update users set role = 'BRAND' where role = 'ADMIN'");
        });
    }

    @Test
    @DisplayName("FR-04, NFR-04: with no admin, start-up creates one from the configured email and audits it")
    void createsTheAdminOnce(CapturedOutput output) throws Exception {
        String email = uniqueEmail();

        bootstrap("  " + email.toUpperCase() + " ").run(null);

        User admin = findByEmail(email);
        assertThat(admin.getEmail()).isEqualTo(email);
        assertThat(admin.getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(admin.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(admin.getDisplayName()).isEqualTo("Wasla Admin");
        assertThat(admin.getLocale()).isEqualTo(UiLocale.en);
        assertThat(admin.isEmailVerified()).isTrue();
        assertThat(admin.getPasswordHash()).isNull();

        List<AuditLog> rows = RlsContext.asSystem(tx,
                () -> auditRows.findByEntityTypeAndEntityIdOrderByCreatedAtAsc("user", admin.getId()));
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().getAction()).isEqualTo("admin_bootstrapped");
        assertThat(rows.getFirst().getActorId()).isNull();
        assertThat(rows.getFirst().getToState()).isEqualTo("ACTIVE");

        assertThat(output.getAll()).contains("First admin created").contains("Forgot password")
                .doesNotContain(email).doesNotContain("token=");
    }

    @Test
    @DisplayName("FR-04: a second start-up changes nothing")
    void secondRunIsANoOp() {
        String email = uniqueEmail();
        assertThat(bootstrap(email).ensureAdmin()).isEqualTo(Outcome.CREATED);
        User first = findByEmail(email);

        assertThat(bootstrap(email).ensureAdmin()).isEqualTo(Outcome.ADMIN_EXISTS);

        assertThat(adminCount()).isEqualTo(1);
        assertThat(findByEmail(email).getUpdatedAt()).isEqualTo(first.getUpdatedAt());
        assertThat(auditRowCount(first.getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("FR-04: an existing admin blocks creation, even when the configured email differs")
    void existingAdminBlocksCreation() {
        User existing = RlsContext.asSystem(tx, () -> users.save(
                new User(uniqueEmail(), "{noop}x", UserRole.ADMIN, "Existing admin", UiLocale.ar)));
        String other = uniqueEmail();

        assertThat(bootstrap(other).ensureAdmin()).isEqualTo(Outcome.ADMIN_EXISTS);

        assertThat(findByEmail(other)).isNull();
        assertThat(adminCount()).isEqualTo(1);
        assertThat(auditRowCount(existing.getId())).isZero();
    }

    @Test
    @DisplayName("FR-04: a non-admin account that already has the email is left alone and no admin is created")
    void existingNonAdminWithThatEmailIsLeftAlone(CapturedOutput output) {
        String email = uniqueEmail();
        User brand = RlsContext.asSystem(tx, () -> users.save(
                new User(email, "{noop}x", UserRole.BRAND, "Some brand", UiLocale.ar)));

        assertThat(bootstrap(email.toUpperCase()).ensureAdmin()).isEqualTo(Outcome.EMAIL_TAKEN);

        User after = findByEmail(email);
        assertThat(after.getId()).isEqualTo(brand.getId());
        assertThat(after.getRole()).isEqualTo(UserRole.BRAND);
        assertThat(after.getPasswordHash()).isEqualTo("{noop}x");
        assertThat(after.isEmailVerified()).isFalse();
        assertThat(after.getDisplayName()).isEqualTo("Some brand");
        assertThat(adminCount()).isZero();
        assertThat(output.getAll()).contains("no admin was created").doesNotContain(email);
    }

    @Test
    @DisplayName("NFR-04: no configured email, or one that is not an address, creates nothing")
    void emptyOrInvalidEmailCreatesNothing() {
        assertThat(unconfigured.ensureAdmin()).isEqualTo(Outcome.NOT_CONFIGURED);
        assertThat(bootstrap("  ").ensureAdmin()).isEqualTo(Outcome.NOT_CONFIGURED);
        assertThat(bootstrap("not-an-email").ensureAdmin()).isEqualTo(Outcome.INVALID_EMAIL);

        assertThat(adminCount()).isZero();
    }

    @Test
    @DisplayName("FR-04: two instances starting together create one admin")
    void twoInstancesStartingTogetherCreateOneAdmin() throws Exception {
        String email = uniqueEmail();
        CyclicBarrier together = new CyclicBarrier(2);
        Callable<Outcome> start = () -> {
            together.await(10, TimeUnit.SECONDS);
            return bootstrap(email).ensureAdmin();
        };

        List<Outcome> outcomes;
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<Outcome>> futures = List.of(pool.submit(start), pool.submit(start));
            outcomes = List.of(futures.get(0).get(30, TimeUnit.SECONDS), futures.get(1).get(30, TimeUnit.SECONDS));
        }

        assertThat(outcomes).containsExactlyInAnyOrder(Outcome.CREATED, Outcome.ADMIN_EXISTS);
        assertThat(adminCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("FR-04: the new admin sets a password through forgot-password and logs in")
    void newAdminSetsAPasswordThroughForgotPasswordAndLogsIn() throws Exception {
        String email = uniqueEmail();
        bootstrap(email).ensureAdmin();

        mvc.perform(json(post("/api/v1/auth/login"), credentials(email, "any password at all")))
                .andExpect(status().isUnauthorized());

        mvc.perform(json(post("/api/v1/auth/forgot-password"), """
                {"email":"%s"}
                """.formatted(email))).andExpect(status().isAccepted());
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mailer).sendPasswordReset(any(User.class), link.capture());
        assertThat(link.getValue()).startsWith("http://localhost:3000/en/reset-password?token=");
        String token = link.getValue().substring(link.getValue().indexOf("token=") + 6);

        mvc.perform(json(post("/api/v1/auth/reset-password"), """
                {"token":"%s","password":"the admin's first password"}
                """.formatted(token))).andExpect(status().isNoContent());

        mvc.perform(json(post("/api/v1/auth/login"), credentials(email, "the admin's first password")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("ADMIN"))
                .andExpect(jsonPath("$.user.emailVerified").value(true));
    }

    private AdminBootstrap bootstrap(String configuredEmail) {
        return new AdminBootstrap(users, audit, tx, clock, configuredEmail);
    }

    private User findByEmail(String email) {
        return RlsContext.asSystem(tx, () -> users.findByEmailIgnoreCase(email).orElse(null));
    }

    private int adminCount() {
        return RlsContext.asSystem(tx,
                () -> jdbc.queryForObject("select count(*) from users where role = 'ADMIN'", Integer.class));
    }

    private int auditRowCount(UUID userId) {
        return RlsContext.asSystem(tx,
                () -> auditRows.findByEntityTypeAndEntityIdOrderByCreatedAtAsc("user", userId).size());
    }

    private static String uniqueEmail() {
        return "admin-" + UUID.randomUUID() + "@example.com";
    }

    private static String credentials(String email, String password) {
        return """
                {"email":"%s","password":"%s"}
                """.formatted(email, password);
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        String ip = "10.99.%d.%d".formatted((int) (Math.random() * 250), (int) (Math.random() * 250));
        return request.contentType(MediaType.APPLICATION_JSON).content(body).with(r -> {
            r.setRemoteAddr(ip);
            return r;
        });
    }
}
