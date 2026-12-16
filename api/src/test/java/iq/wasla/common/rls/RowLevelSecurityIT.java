package iq.wasla.common.rls;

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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.support.TransactionTemplate;

/** NFR-03, FR-03: PostgreSQL row-level security as seen by the API's own database role. */
class RowLevelSecurityIT extends IntegrationTest {

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    User alice;
    User bob;

    @BeforeEach
    void createUsers() {
        alice = RlsContext.asSystem(tx, () -> users.save(newUser("BRAND")));
        bob = RlsContext.asSystem(tx, () -> users.save(newUser("CREATOR")));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void apiRoleCannotBypassRowLevelSecurity() {
        Boolean bypass = tx.execute(s -> jdbc.queryForObject(
                "select rolbypassrls or rolsuper from pg_roles where rolname = current_user", Boolean.class));
        assertThat(bypass).isFalse();
    }

    @Test
    void anonymousTransactionSeesNoUsers() {
        Integer count = tx.execute(s -> jdbc.queryForObject("select count(*) from users", Integer.class));
        assertThat(count).isZero();
    }

    @Test
    void signedInUserSeesOnlyTheirOwnRow() {
        signInAs(alice, "BRAND");

        List<User> visible = users.findAll();

        assertThat(visible).extracting(User::getId).containsExactly(alice.getId());
        assertThat(users.findById(bob.getId())).isEmpty();
    }

    @Test
    void signedInUserCannotUpdateAnotherUser() {
        signInAs(alice, "BRAND");

        Integer updated = tx.execute(s -> jdbc.update(
                "update users set display_name = 'hacked' where id = ?", bob.getId()));

        assertThat(updated).isZero();
    }

    @Test
    void signedInUserCannotChangeOwnRoleStatusEmailVerificationOrReviewStatus() {
        RlsContext.asSystem(tx, () -> jdbc.update("update users set status = 'SUSPENDED' where id = ?", alice.getId()));
        signInAs(alice, "BRAND");

        for (String change : List.of("role = 'ADMIN'", "status = 'ACTIVE'", "email_verified_at = now()",
                "review_status = 'APPROVED'")) {
            assertThatThrownBy(() -> tx.executeWithoutResult(s -> jdbc.update(
                    "update users set " + change + " where id = ?", alice.getId())))
                    .as(change)
                    .rootCause().hasMessageContaining("only an admin or the system");
        }

        Integer renamed = tx.execute(s -> jdbc.update(
                "update users set display_name = 'Alice', role = role where id = ?", alice.getId()));
        assertThat(renamed).isOne();
    }

    @Test
    void adminCanChangeAnotherUsersStatus() {
        signInAs(alice, "ADMIN");

        Integer updated = tx.execute(s -> jdbc.update(
                "update users set status = 'SUSPENDED' where id = ?", bob.getId()));

        assertThat(updated).isOne();
    }

    @Test
    void signedInUserCannotCreateUsersOrReadTokens() {
        signInAs(alice, "BRAND");

        assertThatThrownBy(() -> tx.executeWithoutResult(s -> jdbc.update(
                "insert into users (email, role, display_name) values (?, 'ADMIN', 'x')",
                "sneaky-" + UUID.randomUUID() + "@example.com")))
                .rootCause().hasMessageContaining("row-level security");

        Integer tokens = tx.execute(s -> jdbc.queryForObject("select count(*) from refresh_tokens", Integer.class));
        assertThat(tokens).isZero();
    }

    /** NFR-03, FR-02: password reset tokens are for system code only (V003). */
    @Test
    void passwordResetTokensAreHiddenFromEveryoneButTheSystem() {
        String insert = "insert into password_reset_tokens (user_id, token_hash, expires_at) "
                + "values (?, ?, now() + interval '1 hour')";
        RlsContext.asSystem(tx, () -> jdbc.update(insert, alice.getId(), "hash-" + UUID.randomUUID()));

        // No signed-in user, then the token's own user, then an admin: none of them is the system.
        for (String role : new String[] {null, "BRAND", "ADMIN"}) {
            if (role != null) {
                signInAs(alice, role);
            }
            Integer visible = tx.execute(s -> jdbc.queryForObject(
                    "select count(*) from password_reset_tokens", Integer.class));
            assertThat(visible).as("rows visible to role %s", role).isZero();

            assertThatThrownBy(() -> tx.executeWithoutResult(s -> jdbc.update(
                    insert, alice.getId(), "hash-" + UUID.randomUUID())))
                    .as("insert as role %s", role)
                    .rootCause().hasMessageContaining("row-level security");

            Integer updated = tx.execute(s -> jdbc.update(
                    "update password_reset_tokens set used_at = now() where user_id = ?", alice.getId()));
            assertThat(updated).as("rows updated by role %s", role).isZero();
        }

        Integer asSystem = RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select count(*) from password_reset_tokens where user_id = ?", Integer.class, alice.getId()));
        assertThat(asSystem).isOne();
    }

    @Test
    void adminSeesEveryUser() {
        signInAs(alice, "ADMIN");

        assertThat(users.findAllById(List.of(alice.getId(), bob.getId()))).hasSize(2);
    }

    @Test
    void contextDoesNotLeakIntoTheNextTransaction() {
        signInAs(alice, "BRAND");
        assertThat(users.findById(alice.getId())).isPresent();

        SecurityContextHolder.clearContext();
        String userId = tx.execute(s -> jdbc.queryForObject(
                "select coalesce(current_setting('wasla.user_id', true), '')", String.class));
        assertThat(userId).isEmpty();
        assertThat(users.findById(alice.getId())).isEmpty();
    }

    private static User newUser(String role) {
        return new User("rls-" + UUID.randomUUID() + "@example.com", "{noop}x", UserRole.valueOf(role),
                "RLS " + role, UiLocale.en);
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
