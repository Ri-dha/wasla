package iq.wasla.deals;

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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.support.TransactionTemplate;

/** Two brands, two creators and an admin, with an accepted application between the first brand and creator. */
abstract class DealRlsSupport extends IntegrationTest {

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
    UUID campaign;
    UUID application;

    @BeforeEach
    void createAcceptedApplication() {
        brand = newUser(UserRole.BRAND);
        otherBrand = newUser(UserRole.BRAND);
        creator = newUser(UserRole.CREATOR);
        otherCreator = newUser(UserRole.CREATOR);
        admin = newUser(UserRole.ADMIN);
        brandProfile = brandProfile(brand);
        otherBrandProfile = brandProfile(otherBrand);
        creatorProfile = creatorProfile(creator);
        otherCreatorProfile = creatorProfile(otherCreator);
        campaign = openCampaign(brandProfile);
        application = acceptedApplication(campaign, creatorProfile);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    UUID deal() {
        return deal(campaign, brandProfile, creatorProfile, application);
    }

    UUID deal(UUID campaignId, UUID brandProfileId, UUID creatorProfileId, UUID applicationId) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("""
                insert into deals (campaign_id, brand_profile_id, creator_profile_id, application_id)
                values (?, ?, ?, ?) returning id
                """, UUID.class, campaignId, brandProfileId, creatorProfileId, applicationId));
    }

    static final String DELIVERABLES = "[{\"title\":\"1 reel\",\"type\":\"reel\",\"platform\":\"instagram\",\"dueDate\":\"2027-03-30\"}]";
    static final String PAYMENTS = "[{\"trigger\":\"on_start\",\"amount\":125000,\"dueDate\":\"2027-03-19\"},"
            + "{\"trigger\":\"after_approval\",\"amount\":125000,\"dueDate\":\"2027-04-06\"}]";
    static final String ADD_TERMS = """
            insert into contract_terms (deal_id, version, deliverables, payments, price, revisions, usage_rights,
                                        edited_by, edited_by_user_id, accepted_by_brand_at, accepted_by_creator_at)
            values (?, ?, ?::jsonb, ?::jsonb, 250000, 1, 'ORGANIC_REPOST_3M', ?, ?, %s, %s)
            """;

    /** Version 1 as the system drafts it. */
    void firstTerms(UUID dealId) {
        asSystem(ADD_TERMS.formatted("null", "null"), dealId, 1, DELIVERABLES, PAYMENTS, "SYSTEM", null);
    }

    /** A deal whose only version both sides accepted: locked, and the deal active. */
    UUID lockedDeal() {
        UUID deal = deal();
        firstTerms(deal);
        asSystem("update contract_terms set accepted_by_brand_at = now(), accepted_by_creator_at = now(), locked_at = now() where deal_id = ?", deal);
        asSystem("update deals set state = 'ACTIVE', locked_version = 1, started_at = now() where id = ?", deal);
        return deal;
    }

    UUID acceptedApplication(UUID campaignId, UUID profileId) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("""
                insert into applications (campaign_id, creator_profile_id, state, pitch, proposed_price, decided_at)
                values (?, ?, 'ACCEPTED', 'Pitch', 250000, now()) returning id
                """, UUID.class, campaignId, profileId));
    }

    UUID openCampaign(UUID brandProfileId) {
        return RlsContext.asSystem(tx, () -> {
            UUID id = jdbc.queryForObject("""
                    insert into campaigns (brand_profile_id, title, brief, budget_min, budget_max, application_deadline, content_due_date)
                    values (?, 'Rls campaign', 'Brief', 100000, 200000, '2027-03-20', '2027-03-30') returning id
                    """, UUID.class, brandProfileId);
            jdbc.update("insert into campaign_platforms (campaign_id, platform) values (?, 'INSTAGRAM')", id);
            jdbc.update("insert into campaign_deliverable_types (campaign_id, deliverable_type) values (?, 'REEL')", id);
            jdbc.update("insert into campaign_niches (campaign_id, position, niche_id) values (?, 0, 'food')", id);
            jdbc.update("update campaigns set state = 'OPEN', published_at = now() where id = ?", id);
            return id;
        });
    }

    UUID brandProfile(User user) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("""
                insert into brand_profiles (user_id, name) values (?, 'Rls brand')
                on conflict (user_id) do update set name = excluded.name returning id
                """, UUID.class, user.getId()));
    }

    UUID creatorProfile(User user) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("""
                insert into creator_profiles (user_id, display_name, public_handle)
                values (?, 'Rls creator', app.new_creator_handle('Rls creator')) returning id
                """, UUID.class, user.getId()));
    }

    void asSystem(String sql, Object... args) {
        RlsContext.asSystem(tx, () -> jdbc.update(sql, args));
    }

    Integer update(String sql, Object... args) {
        return tx.execute(s -> jdbc.update(sql, args));
    }

    Integer count(String sql, Object... args) {
        return tx.execute(s -> jdbc.queryForObject(sql, Integer.class, args));
    }

    User newUser(UserRole role) {
        User user = RlsContext.asSystem(tx, () -> users.save(
                new User("rls-" + UUID.randomUUID() + "@example.com", "{noop}x", role, "Rls " + role, UiLocale.en)));
        RlsContext.asSystem(tx, () -> jdbc.update("update users set review_status = 'APPROVED' where id = ?", user.getId()));
        return user;
    }

    static void signInAs(User user) {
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
