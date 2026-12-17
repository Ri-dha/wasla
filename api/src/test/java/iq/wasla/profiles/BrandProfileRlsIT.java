package iq.wasla.profiles;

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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.support.TransactionTemplate;

/** NFR-03, FR-03: row-level security on brand_profiles (V007). */
class BrandProfileRlsIT extends IntegrationTest {

    @Autowired
    UserRepository users;

    @Autowired
    BrandProfileRepository profiles;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    User brand;
    User otherBrand;
    User creator;
    User admin;
    BrandProfile profile;

    @BeforeEach
    void createUsersAndProfile() {
        brand = newUser(UserRole.BRAND);
        otherBrand = newUser(UserRole.BRAND);
        creator = newUser(UserRole.CREATOR);
        admin = newUser(UserRole.ADMIN);
        profile = RlsContext.asSystem(tx, () -> profiles.save(new BrandProfile(brand.getId(), "Zain Cafe")));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("NFR-03: an anonymous request reads no brand profile")
    void anonymousReadsNothing() {
        assertThat(profiles.findById(profile.getId())).isEmpty();
        assertThat(profiles.findAll()).isEmpty();
    }

    @Test
    @DisplayName("FR-03: a creator, another brand and an admin read a brand's profile")
    void everySignedInUserReads() {
        for (User reader : new User[] {creator, otherBrand, brand, admin}) {
            signInAs(reader);
            assertThat(profiles.findById(profile.getId())).isPresent();
        }
    }

    @Test
    @DisplayName("FR-03, NFR-03: another brand and a creator cannot change the profile")
    void othersCannotUpdate() {
        for (User other : new User[] {otherBrand, creator}) {
            signInAs(other);
            Integer changed = tx.execute(s -> jdbc.update(
                    "update brand_profiles set name = 'Taken over' where id = ?", profile.getId()));
            assertThat(changed).isZero();
        }

        signInAs(brand);
        assertThat(profiles.findById(profile.getId()).orElseThrow().getName()).isEqualTo("Zain Cafe");
    }

    @Test
    @DisplayName("FR-03: the owner and an admin change the profile, but the owner cannot hand it to another user")
    void ownerAndAdminUpdate() {
        signInAs(brand);
        Integer byOwner = tx.execute(s -> jdbc.update(
                "update brand_profiles set name = 'Zain Coffee' where id = ?", profile.getId()));
        assertThat(byOwner).isOne();
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> jdbc.update(
                "update brand_profiles set user_id = ? where id = ?", creator.getId(), profile.getId())))
                .rootCause().hasMessageContaining("row-level security");

        signInAs(admin);
        Integer byAdmin = tx.execute(s -> jdbc.update(
                "update brand_profiles set description = 'Checked' where id = ?", profile.getId()));
        assertThat(byAdmin).isOne();
    }

    @Test
    @DisplayName("NFR-03: no signed-in user adds or deletes a profile row")
    void nobodyInsertsOrDeletes() {
        for (User user : new User[] {otherBrand, admin}) {
            signInAs(user);
            assertThatThrownBy(() -> tx.executeWithoutResult(s -> jdbc.update(
                    "insert into brand_profiles (user_id, name) values (?, 'Mine')", otherBrand.getId())))
                    .rootCause().hasMessageContaining("row-level security");
            assertThatThrownBy(() -> tx.executeWithoutResult(s -> jdbc.update(
                    "delete from brand_profiles where id = ?", profile.getId())))
                    .rootCause().hasMessageContaining("permission denied");
        }
    }

    @Test
    @DisplayName("NFR-03: a user has at most one brand profile, and it goes away with the user")
    void oneProfilePerUserAndCascade() {
        assertThatThrownBy(() -> RlsContext.asSystem(tx, () -> jdbc.update(
                "insert into brand_profiles (user_id, name) values (?, 'Second')", brand.getId())))
                .rootCause().hasMessageContaining("brand_profiles_user_id_key");

        RlsContext.asSystem(tx, () -> jdbc.update("delete from users where id = ?", brand.getId()));

        assertThat(RlsContext.asSystem(tx, () -> profiles.findById(profile.getId()))).isEmpty();
    }

    private User newUser(UserRole role) {
        return RlsContext.asSystem(tx, () -> users.save(new User("brand-rls-" + UUID.randomUUID() + "@example.com",
                "{noop}x", role, "Rls " + role, UiLocale.en)));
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
