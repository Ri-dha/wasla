package iq.wasla.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import iq.wasla.IntegrationTest;
import iq.wasla.accounts.UiLocale;
import iq.wasla.accounts.User;
import iq.wasla.accounts.UserRepository;
import iq.wasla.accounts.UserRole;
import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.support.TransactionTemplate;

/** NFR-03: row-level security on the files table (V004). */
class FilesRlsIT extends IntegrationTest {

    private static final String INSERT = "insert into files (owner_id, purpose, object_key, original_name, "
            + "content_type, size_bytes) values (?, 'AVATAR', ?, 'a.png', 'image/png', 10)";

    @Autowired
    UserRepository users;

    @Autowired
    StoredFileRepository files;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    User alice;
    User bob;
    StoredFile alicesFile;

    @BeforeEach
    void createUsersAndFile() {
        alice = RlsContext.asSystem(tx, () -> users.save(newUser()));
        bob = RlsContext.asSystem(tx, () -> users.save(newUser()));
        alicesFile = RlsContext.asSystem(tx, () -> files.save(new StoredFile(alice.getId(), FilePurpose.AVATAR,
                "avatar/2026/" + UUID.randomUUID(), "a.png", "image/png", 10)));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void ownerReadsTheirFile() {
        signInAs(alice, "BRAND");

        assertThat(files.findById(alicesFile.getId())).isPresent();
    }

    @Test
    void anotherUserAndAnonymousCannotReadTheFile() {
        assertThat(files.findById(alicesFile.getId())).isEmpty();

        signInAs(bob, "CREATOR");

        assertThat(files.findById(alicesFile.getId())).isEmpty();
        assertThat(files.findAll()).isEmpty();
    }

    @Test
    void adminReadsAnyFile() {
        signInAs(bob, "ADMIN");

        assertThat(files.findById(alicesFile.getId())).isPresent();
    }

    @Test
    void normalUserCannotInsertUpdateOrDeleteEvenTheirOwnFile() {
        signInAs(alice, "BRAND");

        assertThatThrownBy(() -> tx.executeWithoutResult(s -> jdbc.update(
                INSERT, alice.getId(), "avatar/2026/" + UUID.randomUUID())))
                .rootCause().hasMessageContaining("row-level security");

        Integer updated = tx.execute(s -> jdbc.update(
                "update files set object_key = ? where id = ?", "avatar/2026/" + UUID.randomUUID(), alicesFile.getId()));
        assertThat(updated).isZero();

        Integer deleted = tx.execute(s -> jdbc.update("delete from files where id = ?", alicesFile.getId()));
        assertThat(deleted).isZero();
    }

    @Test
    void adminCannotWriteFilesEither() {
        signInAs(bob, "ADMIN");

        assertThatThrownBy(() -> tx.executeWithoutResult(s -> jdbc.update(
                INSERT, bob.getId(), "avatar/2026/" + UUID.randomUUID())))
                .rootCause().hasMessageContaining("row-level security");

        Integer deleted = tx.execute(s -> jdbc.update("delete from files where id = ?", alicesFile.getId()));
        assertThat(deleted).isZero();
    }

    @Test
    void purposeOutsideTheListIsRefused() {
        assertThatThrownBy(() -> RlsContext.asSystem(tx, () -> jdbc.update(
                INSERT.replace("'AVATAR'", "'OTHER'"), alice.getId(), "other/2026/" + UUID.randomUUID())))
                .rootCause().hasMessageContaining("files_purpose_check");
    }

    private static User newUser() {
        return new User("files-" + UUID.randomUUID() + "@example.com", "{noop}x", UserRole.BRAND, "Files",
                UiLocale.en);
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
