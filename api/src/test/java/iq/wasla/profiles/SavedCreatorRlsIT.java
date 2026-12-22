package iq.wasla.profiles;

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
import org.springframework.transaction.support.TransactionTemplate;

/** NFR-03, FR-03: row-level security on saved_creators (V015). */
class SavedCreatorRlsIT extends IntegrationTest {

    private static final String INSERT = "insert into saved_creators (brand_profile_id, creator_profile_id) values (?, ?)";

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    User brand;
    User otherBrand;
    User creator;
    User otherCreator;
    User admin;
    UUID brandProfile;
    UUID otherBrandProfile;
    UUID creatorProfile;
    UUID otherCreatorProfile;

    @BeforeEach
    void saveCreators() {
        brand = newUser(UserRole.BRAND);
        otherBrand = newUser(UserRole.BRAND);
        creator = newUser(UserRole.CREATOR);
        otherCreator = newUser(UserRole.CREATOR);
        admin = newUser(UserRole.ADMIN);
        brandProfile = brandProfile(brand);
        otherBrandProfile = brandProfile(otherBrand);
        creatorProfile = creatorProfile(creator);
        otherCreatorProfile = creatorProfile(otherCreator);
        asSystem(INSERT, brandProfile, creatorProfile);
        asSystem(INSERT, otherBrandProfile, creatorProfile);
        asSystem(INSERT, otherBrandProfile, otherCreatorProfile);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("NFR-03, FR-03: a brand reads only its own saved list and cannot add to or remove from another brand's")
    void brandKeepsToItsOwnList() {
        signInAs(brand);

        assertThat(savedRows()).containsExactly(brandProfile + ":" + creatorProfile);
        assertThatThrownBy(() -> update(INSERT, otherBrandProfile, creatorProfile))
                .rootCause().hasMessageContaining("row-level security");
        assertThat(update("delete from saved_creators where brand_profile_id = ?", otherBrandProfile)).isZero();

        assertThat(update(INSERT, brandProfile, otherCreatorProfile)).isOne();
        assertThat(update("delete from saved_creators where brand_profile_id = ? and creator_profile_id = ?",
                brandProfile, creatorProfile)).isOne();
        assertThat(savedRows()).containsExactly(brandProfile + ":" + otherCreatorProfile);
        assertThat(asSystemCount(otherBrandProfile)).isEqualTo(2);
    }

    @Test
    @DisplayName("NFR-03: a saved row is never updated, and a brand saves only a creator it can see")
    void noUpdatesAndOnlyVisibleCreators() {
        signInAs(brand);

        assertThatThrownBy(() -> update("update saved_creators set created_at = now() where brand_profile_id = ?", brandProfile))
                .rootCause().hasMessageContaining("permission denied");

        asSystem("update users set status = 'SUSPENDED' where id = ?", otherCreator.getId());
        assertThatThrownBy(() -> update(INSERT, brandProfile, otherCreatorProfile))
                .rootCause().hasMessageContaining("row-level security");
    }

    @Test
    @DisplayName("NFR-03, FR-03: a creator never reads who saved them and cannot write a row")
    void creatorReadsNothing() {
        signInAs(creator);

        assertThat(savedRows()).isEmpty();
        assertThatThrownBy(() -> update(INSERT, brandProfile, otherCreatorProfile))
                .rootCause().hasMessageContaining("row-level security");
        assertThat(update("delete from saved_creators where creator_profile_id = ?", creatorProfile)).isZero();
        assertThat(asSystemCount(otherBrandProfile)).isEqualTo(2);
    }

    @Test
    @DisplayName("NFR-03: an admin reads every saved row and changes none; a request with no user reads nothing")
    void adminReadsAllAnonymousNothing() {
        assertThat(savedRows()).isEmpty();

        signInAs(admin);
        assertThat(savedRows()).contains(brandProfile + ":" + creatorProfile, otherBrandProfile + ":" + creatorProfile,
                otherBrandProfile + ":" + otherCreatorProfile);
        assertThatThrownBy(() -> update(INSERT, brandProfile, otherCreatorProfile))
                .rootCause().hasMessageContaining("row-level security");
        assertThat(update("delete from saved_creators where brand_profile_id = ?", brandProfile)).isZero();
    }

    private List<String> savedRows() {
        return tx.execute(s -> jdbc.queryForList(
                "select brand_profile_id || ':' || creator_profile_id from saved_creators", String.class));
    }

    private Integer asSystemCount(UUID brandProfileId) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select count(*) from saved_creators where brand_profile_id = ?", Integer.class, brandProfileId));
    }

    private UUID brandProfile(User owner) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("""
                insert into brand_profiles (user_id, name) values (?, 'Rls brand')
                on conflict (user_id) do update set name = excluded.name returning id
                """, UUID.class, owner.getId()));
    }

    private UUID creatorProfile(User user) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("""
                insert into creator_profiles (user_id, display_name, public_handle)
                values (?, 'Rls creator', app.new_creator_handle('Rls creator')) returning id
                """, UUID.class, user.getId()));
    }

    private void asSystem(String sql, Object... args) {
        RlsContext.asSystem(tx, () -> jdbc.update(sql, args));
    }

    private Integer update(String sql, Object... args) {
        return tx.execute(s -> jdbc.update(sql, args));
    }

    private User newUser(UserRole role) {
        User user = RlsContext.asSystem(tx, () -> users.save(
                new User("saved-" + UUID.randomUUID() + "@example.com", "{noop}x", role, "Saved " + role, UiLocale.en)));
        asSystem("update users set review_status = 'APPROVED' where id = ?", user.getId());
        return user;
    }

    private static void signInAs(User user) {
        Jwt jwt = Jwt.withTokenValue("test")
                .header("alg", "none")
                .subject(user.getId().toString())
                .claim("role", user.getRole().name())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }
}
