package iq.wasla.profiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import iq.wasla.IntegrationTest;
import iq.wasla.accounts.ReviewStatus;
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

/** NFR-03, FR-03, FR-05: row-level security on creator_profiles and its niche and language lists (V008). */
class CreatorProfileRlsIT extends IntegrationTest {

    @Autowired
    UserRepository users;

    @Autowired
    CreatorProfileRepository profiles;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    User owner;
    User brand;
    User admin;
    UUID profileId;

    @BeforeEach
    void createProfile() {
        owner = newUser(UserRole.CREATOR);
        brand = newUser(UserRole.BRAND);
        admin = newUser(UserRole.ADMIN);
        profileId = RlsContext.asSystem(tx, () -> {
            UUID id = jdbc.queryForObject("""
                    insert into creator_profiles (user_id, display_name, public_handle)
                    values (?, 'Owner', app.new_creator_handle('Rls Owner')) returning id
                    """, UUID.class, owner.getId());
            jdbc.update("insert into creator_profile_niches (creator_profile_id, position, niche_id) values (?, 0, 'food')", id);
            jdbc.update("insert into creator_profile_languages (creator_profile_id, language_id) values (?, 'ar')", id);
            return id;
        });
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("NFR-03: the owner reads and updates their own profile and its lists, whatever the account's review status")
    void ownerReadsAndUpdatesTheirProfile() {
        signInAs(owner);

        assertThat(profiles.findByUserId(owner.getId())).isPresent();
        assertThat(count("creator_profile_niches")).isOne();
        assertThat(count("creator_profile_languages")).isOne();
        assertThat(update("update creator_profiles set bio = 'Hello' where id = ?", profileId)).isOne();
        assertThat(update("insert into creator_profile_niches (creator_profile_id, position, niche_id) values (?, 1, 'tech')",
                profileId)).isOne();
        assertThat(update("delete from creator_profile_languages where creator_profile_id = ?", profileId)).isOne();
    }

    @Test
    @DisplayName("FR-05: the public handle and the owner of a profile never change; the owner cannot add or delete a profile")
    void handleIsFixedAndRowsAreAddedBySystemOnly() {
        signInAs(owner);

        assertThatThrownBy(() -> update("update creator_profiles set public_handle = 'another-handle' where id = ?", profileId))
                .rootCause().hasMessageContaining("handle and owner cannot change");
        assertThatThrownBy(() -> update(
                "insert into creator_profiles (user_id, display_name, public_handle) values (?, 'Again', 'again-handle')",
                owner.getId())).rootCause().hasMessageContaining("row-level security");
        assertThat(update("delete from creator_profiles where id = ?", profileId)).isZero();
    }

    @Test
    @DisplayName("FR-03: another signed-in user reads a profile only while its account is active and approved")
    void othersReadOnlyVisibleAccounts() {
        signInAs(brand);
        assertThat(profiles.findById(profileId)).isEmpty();
        assertThat(count("creator_profile_niches")).isZero();
        assertThat(count("creator_profile_languages")).isZero();

        setAccount(ReviewStatus.APPROVED, "ACTIVE");
        assertThat(profiles.findById(profileId)).isPresent();
        assertThat(count("creator_profile_niches")).isOne();
        assertThat(count("creator_profile_languages")).isOne();

        setAccount(ReviewStatus.APPROVED, "SUSPENDED");
        assertThat(profiles.findById(profileId)).isEmpty();
        assertThat(count("creator_profile_niches")).isZero();

        setAccount(ReviewStatus.REJECTED, "ACTIVE");
        assertThat(profiles.findById(profileId)).isEmpty();
    }

    @Test
    @DisplayName("FR-03: the owner of a profile cannot make it visible by writing the visibility column")
    void ownerCannotSetVisibility() {
        signInAs(owner);
        assertThat(update("update creator_profiles set account_visible = true where id = ?", profileId)).isOne();

        signInAs(brand);
        assertThat(profiles.findById(profileId)).isEmpty();
        assertThat(count("creator_profile_niches")).isZero();
    }

    @Test
    @DisplayName("NFR-03: another user cannot change a profile or its lists, even a visible one")
    void othersCannotChangeAProfile() {
        setAccount(ReviewStatus.APPROVED, "ACTIVE");
        signInAs(brand);

        assertThat(update("update creator_profiles set display_name = 'Hacked' where id = ?", profileId)).isZero();
        assertThat(update("delete from creator_profiles where id = ?", profileId)).isZero();
        assertThat(update("update creator_profile_niches set niche_id = 'tech' where creator_profile_id = ?", profileId)).isZero();
        assertThat(update("delete from creator_profile_niches where creator_profile_id = ?", profileId)).isZero();
        assertThat(update("delete from creator_profile_languages where creator_profile_id = ?", profileId)).isZero();
        assertThatThrownBy(() -> update(
                "insert into creator_profile_niches (creator_profile_id, position, niche_id) values (?, 1, 'tech')", profileId))
                .rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> update(
                "insert into creator_profile_languages (creator_profile_id, language_id) values (?, 'en')", profileId))
                .rootCause().hasMessageContaining("row-level security");
    }

    @Test
    @DisplayName("NFR-03, FR-04: an admin reads every profile, approved or not, and changes none")
    void adminReadsAll() {
        signInAs(admin);

        assertThat(profiles.findById(profileId)).isPresent();
        assertThat(count("creator_profile_niches")).isOne();
        assertThat(update("update creator_profiles set display_name = 'Admin was here' where id = ?", profileId)).isZero();
    }

    @Test
    @DisplayName("NFR-03, PRD A6: a request with no user reads nothing through the tables, even of an approved account")
    void anonymousReadsNothing() {
        setAccount(ReviewStatus.APPROVED, "ACTIVE");

        assertThat(profiles.findAll()).isEmpty();
        assertThat(count("creator_profile_niches")).isZero();
        assertThat(count("creator_profile_languages")).isZero();
    }

    @Test
    @DisplayName("FR-05: a profile has at most 3 niches, each once")
    void atMostThreeDistinctNiches() {
        signInAs(owner);
        String insert = "insert into creator_profile_niches (creator_profile_id, position, niche_id) values (?, ?, ?)";

        assertThatThrownBy(() -> update(insert, profileId, 1, "food"))
                .rootCause().hasMessageContaining("creator_profile_niches_distinct");
        update(insert, profileId, 1, "tech");
        update(insert, profileId, 2, "travel");
        assertThatThrownBy(() -> update(insert, profileId, 3, "music"))
                .rootCause().hasMessageContaining("position_check");
        assertThatThrownBy(() -> update(insert, profileId, 2, "music"))
                .rootCause().hasMessageContaining("creator_profile_niches_pkey");
    }

    @Test
    @DisplayName("NFR-03: the visibility helper tells a signed-in user one boolean and the users table stays closed")
    void visibilityHelperLeaksNoUserRow() {
        setAccount(ReviewStatus.APPROVED, "ACTIVE");
        signInAs(brand);

        Boolean visible = tx.execute(
                s -> jdbc.queryForObject("select app.is_visible_account(?)", Boolean.class, owner.getId()));
        Integer userRows = tx.execute(
                s -> jdbc.queryForObject("select count(*) from users where id = ?", Integer.class, owner.getId()));
        assertThat(visible).isTrue();
        assertThat(userRows).isZero();
    }

    private void setAccount(ReviewStatus review, String status) {
        RlsContext.asSystem(tx, () -> jdbc.update("update users set review_status = ?, status = ? where id = ?",
                review.name(), status, owner.getId()));
    }

    private Integer count(String table) {
        return tx.execute(s -> jdbc.queryForObject(
                "select count(*) from " + table + " where creator_profile_id = ?", Integer.class, profileId));
    }

    private Integer update(String sql, Object... args) {
        return tx.execute(s -> jdbc.update(sql, args));
    }

    private User newUser(UserRole role) {
        return RlsContext.asSystem(tx, () -> users.save(
                new User("rls-" + UUID.randomUUID() + "@example.com", "{noop}x", role, "Rls " + role, UiLocale.en)));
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
