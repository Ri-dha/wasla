package iq.wasla.common.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import iq.wasla.IntegrationTest;
import iq.wasla.accounts.UiLocale;
import iq.wasla.accounts.User;
import iq.wasla.accounts.UserRepository;
import iq.wasla.accounts.UserRole;
import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * SRS: "Every state change on deals, deliverables and payments writes an audit row: who, from,
 * to, when." NFR-03: the audit log is append-only for the API's database role and readable
 * only by an admin.
 */
class AuditLogIT extends IntegrationTest {

    @Autowired
    AuditLogService audit;

    @Autowired
    AuditLogRepository auditRows;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    User alice;
    User bob;
    UUID entityId;

    @BeforeEach
    void createUsers() {
        alice = RlsContext.asSystem(tx, () -> users.save(newUser("BRAND")));
        bob = RlsContext.asSystem(tx, () -> users.save(newUser("CREATOR")));
        entityId = UUID.randomUUID();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Audit row (who, from, to, when): a signed-in user's record is stored with their id")
    void signedInUsersRecordIsStoredWithTheirId() {
        Instant before = Instant.now().minusSeconds(1);
        signInAs(alice, "BRAND");

        AuditLog written = tx.execute(s -> audit.record("deal", entityId, "status_changed", "PROPOSED", "ACCEPTED"));

        AuditLog stored = onlyRowAsAdmin();
        assertThat(stored.getId()).isEqualTo(written.getId());
        assertThat(stored.getActorId()).isEqualTo(alice.getId());
        assertThat(stored.getEntityType()).isEqualTo("deal");
        assertThat(stored.getEntityId()).isEqualTo(entityId);
        assertThat(stored.getAction()).isEqualTo("status_changed");
        assertThat(stored.getFromState()).isEqualTo("PROPOSED");
        assertThat(stored.getToState()).isEqualTo("ACCEPTED");
        assertThat(stored.getCreatedAt()).isBetween(before, Instant.now().plusSeconds(1));
    }

    @Test
    @DisplayName("Audit row (who, from, to, when): a system record is stored with a null actor")
    void systemRecordIsStoredWithNullActor() {
        RlsContext.asSystem(tx, () -> {
            audit.record("payment", entityId, "expired", "PENDING", null);
        });

        AuditLog stored = onlyRowAsAdmin();
        assertThat(stored.getActorId()).isNull();
        assertThat(stored.getFromState()).isEqualTo("PENDING");
        assertThat(stored.getToState()).isNull();
        assertThat(stored.getCreatedAt()).isNotNull();
    }

    @Test
    @DisplayName("Audit row: system work done during a signed-in request still names the user")
    void systemWorkForASignedInUserKeepsTheActor() {
        signInAs(alice, "BRAND");

        RlsContext.asSystem(tx, () -> {
            audit.record("deal", entityId, "status_changed", "ACCEPTED", "COMPLETED");
        });

        assertThat(onlyRowAsAdmin().getActorId()).isEqualTo(alice.getId());
    }

    @Test
    @DisplayName("NFR-03: a signed-in user cannot write an audit row naming another actor, or no actor")
    void signedInUserCannotWriteARowNamingAnotherActor() {
        signInAs(alice, "BRAND");

        assertThatThrownBy(() -> tx.executeWithoutResult(s -> insertRow(bob.getId())))
                .rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> insertRow(null)))
                .rootCause().hasMessageContaining("row-level security");
        // Their own id is accepted.
        tx.executeWithoutResult(s -> insertRow(alice.getId()));

        assertThat(rowsAsAdmin()).extracting(AuditLog::getActorId).containsExactly(alice.getId());
    }

    @Test
    @DisplayName("NFR-03: a request with nobody signed in cannot write an audit row outside system work")
    void anonymousCannotWriteAuditRows() {
        assertThatThrownBy(() -> tx.executeWithoutResult(
                s -> audit.record("deal", entityId, "status_changed", "PROPOSED", "ACCEPTED")))
                .rootCause().hasMessageContaining("row-level security");

        assertThat(rowsAsAdmin()).isEmpty();
    }

    @Test
    @DisplayName("NFR-03: a normal user cannot read audit rows, not even their own, but an admin can")
    void normalUserCannotReadAuditRowsButAdminCan() {
        signInAs(alice, "BRAND");
        tx.executeWithoutResult(s -> audit.record("deal", entityId, "status_changed", "PROPOSED", "ACCEPTED"));

        assertThat(auditRows.findByEntityTypeAndEntityIdOrderByCreatedAtAsc("deal", entityId)).isEmpty();
        assertThat(visibleRowCount()).isZero();

        signInAs(bob, "CREATOR");
        assertThat(auditRows.findByEntityTypeAndEntityIdOrderByCreatedAtAsc("deal", entityId)).isEmpty();

        SecurityContextHolder.clearContext();
        assertThat(visibleRowCount()).isZero();

        signInAs(bob, "ADMIN");
        assertThat(auditRows.findByEntityTypeAndEntityIdOrderByCreatedAtAsc("deal", entityId)).hasSize(1);
    }

    @Test
    @DisplayName("NFR-03: nobody can update or delete audit rows through the API's database role")
    void nobodyCanUpdateOrDeleteAuditRows() {
        RlsContext.asSystem(tx, () -> {
            audit.record("deal", entityId, "status_changed", "PROPOSED", "ACCEPTED");
        });
        List<String> statements = List.of(
                "update audit_log set to_state = 'REJECTED' where entity_id = ?",
                "update audit_log set actor_id = null where entity_id = ?",
                "delete from audit_log where entity_id = ?");

        for (String sql : statements) {
            signInAs(alice, "BRAND");
            assertDenied("user", () -> tx.executeWithoutResult(s -> jdbc.update(sql, entityId)));
            signInAs(alice, "ADMIN");
            assertDenied("admin", () -> tx.executeWithoutResult(s -> jdbc.update(sql, entityId)));
            SecurityContextHolder.clearContext();
            assertDenied("anonymous", () -> tx.executeWithoutResult(s -> jdbc.update(sql, entityId)));
            assertDenied("system", () -> RlsContext.asSystem(tx, () -> {
                jdbc.update(sql, entityId);
            }));
        }
        assertDenied("truncate", () -> RlsContext.asSystem(tx, () -> jdbc.execute("truncate audit_log")));

        // The grants themselves: read and append only.
        String privileges = tx.execute(s -> jdbc.queryForObject("""
                select concat_ws(',',
                    case when has_table_privilege(current_user, 'audit_log', 'SELECT') then 'select' end,
                    case when has_table_privilege(current_user, 'audit_log', 'INSERT') then 'insert' end,
                    case when has_table_privilege(current_user, 'audit_log', 'UPDATE') then 'update' end,
                    case when has_table_privilege(current_user, 'audit_log', 'DELETE') then 'delete' end,
                    case when has_table_privilege(current_user, 'audit_log', 'TRUNCATE') then 'truncate' end)
                """, String.class));
        assertThat(privileges).isEqualTo("select,insert");

        AuditLog stored = onlyRowAsAdmin();
        assertThat(stored.getToState()).isEqualTo("ACCEPTED");
    }

    @Test
    @DisplayName("Audit row: the record joins the caller's transaction and rolls back with it")
    void recordJoinsTheCallersTransaction() {
        signInAs(alice, "BRAND");

        tx.executeWithoutResult(s -> {
            audit.record("deal", entityId, "status_changed", "PROPOSED", "ACCEPTED");
            s.setRollbackOnly();
        });
        assertThat(rowsAsAdmin()).isEmpty();

        assertThatThrownBy(() -> audit.record("deal", entityId, "status_changed", "PROPOSED", "ACCEPTED"))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(rowsAsAdmin()).isEmpty();
    }

    private Integer visibleRowCount() {
        return tx.execute(s -> jdbc.queryForObject("select count(*) from audit_log", Integer.class));
    }

    private void insertRow(UUID actorId) {
        jdbc.update("""
                insert into audit_log (actor_id, entity_type, entity_id, action, from_state, to_state)
                values (?, 'deal', ?, 'status_changed', 'PROPOSED', 'ACCEPTED')
                """, actorId, entityId);
    }

    private static void assertDenied(String who, Runnable work) {
        assertThatThrownBy(work::run).as(who).rootCause().hasMessageContaining("permission denied for table audit_log");
    }

    private AuditLog onlyRowAsAdmin() {
        List<AuditLog> rows = rowsAsAdmin();
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    /** Reads this test's rows the way the admin screens will: as a signed-in ADMIN, not as system. */
    private List<AuditLog> rowsAsAdmin() {
        var previous = SecurityContextHolder.getContext().getAuthentication();
        signInAs(bob, "ADMIN");
        try {
            return auditRows.findAll().stream().filter(row -> row.getEntityId().equals(entityId)).toList();
        } finally {
            SecurityContextHolder.getContext().setAuthentication(previous);
        }
    }

    private static User newUser(String role) {
        return new User("audit-" + UUID.randomUUID() + "@example.com", "{noop}x", UserRole.valueOf(role),
                "Audit " + role, UiLocale.en);
    }

    private static void signInAs(User user, String role) {
        Jwt jwt = Jwt.withTokenValue("test")
                .header("alg", "none")
                .subject(user.getId().toString())
                .claim("role", role)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }
}
