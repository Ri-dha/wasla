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

/** NFR-03, FR-03, FR-05: row-level security and the constraints on rate_cards (V009). */
class CreatorRateCardRlsIT extends IntegrationTest {

    private static final String INSERT =
            "insert into rate_cards (creator_profile_id, platform, format, price) values (?, ?, ?, ?)";

    @Autowired
    UserRepository users;

    @Autowired
    CreatorRateCardRepository rates;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    User owner;
    User otherCreator;
    User brand;
    User admin;
    UUID profileId;
    UUID otherProfileId;
    UUID rateId;

    @BeforeEach
    void createRate() {
        owner = newUser(UserRole.CREATOR);
        otherCreator = newUser(UserRole.CREATOR);
        brand = newUser(UserRole.BRAND);
        admin = newUser(UserRole.ADMIN);
        profileId = newProfile(owner);
        otherProfileId = newProfile(otherCreator);
        rateId = RlsContext.asSystem(tx, () -> jdbc.queryForObject(INSERT + " returning id", UUID.class,
                profileId, "INSTAGRAM", "REEL", 250_000));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("NFR-03: the owner reads, adds, changes and removes their own rates")
    void ownerManagesTheirRates() {
        signInAs(owner);

        assertThat(rates.findByCreatorProfileIdOrderByCreatedAtAscIdAsc(profileId)).hasSize(1);
        assertThat(update(INSERT, profileId, "TIKTOK", "VIDEO", 100_000)).isOne();
        assertThat(update("update rate_cards set price = 300000 where id = ?", rateId)).isOne();
        assertThat(update("delete from rate_cards where id = ?", rateId)).isOne();
    }

    @Test
    @DisplayName("FR-03: others read a rate card only while its creator's account is active and approved")
    void othersReadOnlyVisibleAccounts() {
        signInAs(brand);
        assertThat(rates.findById(rateId)).isEmpty();

        setOwner("APPROVED", "ACTIVE");
        assertThat(rates.findById(rateId)).isPresent();

        setOwner("APPROVED", "SUSPENDED");
        assertThat(rates.findById(rateId)).isEmpty();

        setOwner("PENDING", "ACTIVE");
        assertThat(rates.findById(rateId)).isEmpty();
    }

    @Test
    @DisplayName("NFR-03: another user cannot add, change or remove a creator's rate, nor move their own onto that profile")
    void othersCannotChangeARate() {
        setOwner("APPROVED", "ACTIVE");
        UUID othersRate = RlsContext.asSystem(tx, () -> jdbc.queryForObject(INSERT + " returning id", UUID.class,
                otherProfileId, "YOUTUBE", "VIDEO", 500_000));

        for (User user : new User[] {brand, otherCreator}) {
            signInAs(user);
            assertThat(update("update rate_cards set price = 1 where id = ?", rateId)).isZero();
            assertThat(update("delete from rate_cards where id = ?", rateId)).isZero();
            assertThatThrownBy(() -> update(INSERT, profileId, "TIKTOK", "VIDEO", 1))
                    .rootCause().hasMessageContaining("row-level security");
        }
        signInAs(otherCreator);
        assertThatThrownBy(() -> update("update rate_cards set creator_profile_id = ? where id = ?", profileId, othersRate))
                .rootCause().hasMessageContaining("row-level security");
    }

    @Test
    @DisplayName("NFR-03, FR-04: an admin reads and changes every rate")
    void adminReadsAndChangesAll() {
        signInAs(admin);

        assertThat(rates.findById(rateId)).isPresent();
        assertThat(update("update rate_cards set price = 275000 where id = ?", rateId)).isOne();
        assertThat(update("delete from rate_cards where id = ?", rateId)).isOne();
    }

    @Test
    @DisplayName("NFR-03, PRD A6: a request with no user reads no rate, even of an approved account")
    void anonymousReadsNothing() {
        setOwner("APPROVED", "ACTIVE");

        assertThat(rates.findAll()).isEmpty();
    }

    @Test
    @DisplayName("FR-05: one rate per platform and format, a positive price, 1 to 20 pieces, known platforms and formats")
    void constraints() {
        signInAs(owner);

        assertThatThrownBy(() -> update(INSERT, profileId, "INSTAGRAM", "REEL", 1))
                .rootCause().hasMessageContaining("rate_cards_platform_format_key");
        assertThatThrownBy(() -> update(INSERT, profileId, "INSTAGRAM", "STORY", 0))
                .rootCause().hasMessageContaining("rate_cards_price_check");
        assertThatThrownBy(() -> update(INSERT, profileId, "FACEBOOK", "POST", 1))
                .rootCause().hasMessageContaining("rate_cards_platform_check");
        assertThatThrownBy(() -> update(INSERT, profileId, "INSTAGRAM", "CAROUSEL", 1))
                .rootCause().hasMessageContaining("rate_cards_format_check");
        for (int quantity : new int[] {0, 21}) {
            assertThatThrownBy(() -> update("update rate_cards set quantity = ? where id = ?", quantity, rateId))
                    .rootCause().hasMessageContaining("rate_cards_quantity_check");
        }
        assertThat(rates.findById(rateId).orElseThrow().getQuantity()).isOne();
    }

    private void setOwner(String review, String status) {
        RlsContext.asSystem(tx, () -> jdbc.update("update users set review_status = ?, status = ? where id = ?",
                review, status, owner.getId()));
    }

    private Integer update(String sql, Object... args) {
        return tx.execute(s -> jdbc.update(sql, args));
    }

    private UUID newProfile(User user) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("""
                insert into creator_profiles (user_id, display_name, public_handle)
                values (?, 'Rates', app.new_creator_handle('Rates')) returning id
                """, UUID.class, user.getId()));
    }

    private User newUser(UserRole role) {
        return RlsContext.asSystem(tx, () -> users.save(
                new User("rates-" + UUID.randomUUID() + "@example.com", "{noop}x", role, "Rates " + role, UiLocale.en)));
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
