package iq.wasla.campaigns;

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

/** NFR-03, FR-03, FR-09: row-level security and the database rules on campaigns and their lists (V010). */
class CampaignRlsIT extends IntegrationTest {

    private static final String[] LISTS = {"campaign_platforms", "campaign_deliverable_types", "campaign_niches"};

    @Autowired
    UserRepository users;

    @Autowired
    CampaignRepository campaigns;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    User owner;
    User otherBrand;
    User creator;
    User admin;
    UUID ownerProfile;
    UUID otherProfile;
    UUID draft;
    UUID open;

    @BeforeEach
    void createCampaigns() {
        owner = newUser(UserRole.BRAND);
        otherBrand = newUser(UserRole.BRAND);
        creator = newUser(UserRole.CREATOR);
        admin = newUser(UserRole.ADMIN);
        ownerProfile = brandProfile(owner);
        otherProfile = brandProfile(otherBrand);
        setAccount("APPROVED", "ACTIVE");
        draft = newCampaign("Draft");
        open = newCampaign("Open");
        RlsContext.asSystem(tx, () -> publish(open));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("NFR-03, FR-08: the owning brand reads and writes its own campaigns in any state")
    void ownerReadsAndWritesItsOwn() {
        signInAs(owner);

        assertThat(campaigns.findById(draft)).isPresent();
        assertThat(campaigns.findById(open)).isPresent();
        assertThat(update("update campaigns set title = 'Renamed' where id = ?", draft)).isOne();
        assertThat(update("update campaigns set title = 'Renamed' where id = ?", open)).isOne();
        assertThat(update("insert into campaigns (brand_profile_id, title) values (?, 'Another')", ownerProfile)).isOne();
        assertThat(update("delete from campaign_platforms where campaign_id = ?", draft)).isOne();
        assertThat(update("insert into campaign_platforms (campaign_id, platform) values (?, 'TIKTOK')", draft)).isOne();
    }

    @Test
    @DisplayName("FR-03: another brand cannot read a draft or change any campaign, and cannot add one for someone else")
    void anotherBrandIsShutOut() {
        signInAs(otherBrand);

        assertThat(campaigns.findById(draft)).isEmpty();
        assertThat(campaigns.findById(open)).isPresent();
        for (String table : LISTS) {
            assertThat(count(table, draft)).isZero();
            assertThat(count(table, open)).isOne();
        }
        for (UUID id : new UUID[] {draft, open}) {
            assertThat(update("update campaigns set title = 'Hacked' where id = ?", id)).isZero();
            assertThat(update("update campaigns set brand_profile_id = ? where id = ?", otherProfile, id)).isZero();
            assertThat(update("delete from campaigns where id = ?", id)).isZero();
            assertThat(update("delete from campaign_niches where campaign_id = ?", id)).isZero();
            assertThatThrownBy(() -> update("insert into campaign_platforms (campaign_id, platform) values (?, 'YOUTUBE')", id))
                    .rootCause().hasMessageContaining("row-level security");
        }
        assertThatThrownBy(() -> update("insert into campaigns (brand_profile_id, title) values (?, 'Planted')", ownerProfile))
                .rootCause().hasMessageContaining("row-level security");
    }

    @Test
    @DisplayName("FR-03: a creator reads an open campaign with its lists and not a draft, and changes neither")
    void creatorReadsOpenOnly() {
        signInAs(creator);

        assertThat(campaigns.findById(open)).isPresent();
        assertThat(campaigns.findById(draft)).isEmpty();
        for (String table : LISTS) {
            assertThat(count(table, open)).isOne();
            assertThat(count(table, draft)).isZero();
        }
        assertThat(update("update campaigns set title = 'Hacked' where id = ?", open)).isZero();
        assertThat(update("delete from campaigns where id = ?", open)).isZero();
    }

    @Test
    @DisplayName("FR-03: an open campaign of a suspended or unapproved brand is hidden from others, not from its owner")
    void hiddenWhileTheBrandIsNotVisible() {
        for (String[] account : new String[][] {{"APPROVED", "SUSPENDED"}, {"PENDING", "ACTIVE"}, {"REJECTED", "ACTIVE"}}) {
            setAccount(account[0], account[1]);
            for (User viewer : new User[] {creator, otherBrand}) {
                signInAs(viewer);
                assertThat(campaigns.findById(open)).isEmpty();
                assertThat(count("campaign_niches", open)).isZero();
            }
            signInAs(owner);
            assertThat(campaigns.findById(open)).isPresent();
        }
        setAccount("APPROVED", "ACTIVE");
        signInAs(creator);
        assertThat(campaigns.findById(open)).isPresent();
    }

    @Test
    @DisplayName("NFR-03, FR-09: an admin reads every campaign and may close an open one, and change nothing else")
    void adminReadsAllAndOnlyCloses() {
        setAccount("PENDING", "SUSPENDED");
        signInAs(admin);

        assertThat(campaigns.findById(draft)).isPresent();
        assertThat(campaigns.findById(open)).isPresent();
        assertThat(count("campaign_platforms", draft)).isOne();
        assertThatThrownBy(() -> update("update campaigns set title = 'Admin was here' where id = ?", open))
                .rootCause().hasMessageContaining("an admin may only close it");
        assertThatThrownBy(() -> update("update campaigns set state = 'OPEN', published_at = now() where id = ?", draft))
                .rootCause().hasMessageContaining("an admin may only close it");
        assertThat(update("delete from campaigns where id = ?", draft)).isZero();
        assertThat(update("delete from campaign_niches where campaign_id = ?", draft)).isZero();
        assertThat(update("update campaigns set state = 'CLOSED', closed_at = now() where id = ?", open)).isOne();
    }

    @Test
    @DisplayName("NFR-03: a request with no user reads nothing")
    void anonymousReadsNothing() {
        assertThat(campaigns.findAll()).isEmpty();
        for (String table : LISTS) {
            assertThat(count(table, open)).isZero();
        }
    }

    @Test
    @DisplayName("FR-08: only the owner deletes a campaign, and only while it is a draft")
    void deleteOnlyADraft() {
        signInAs(owner);

        assertThat(update("delete from campaigns where id = ?", open)).isZero();
        assertThat(update("delete from campaigns where id = ?", draft)).isOne();
        assertThat(count("campaign_platforms", draft)).isZero();
    }

    @Test
    @DisplayName("FR-09: the state moves only draft, open, closed, completed; nothing reopens or skips, and only the system completes")
    void stateMovesOnlyForward() {
        signInAs(owner);

        refusedMove(draft, "CLOSED");
        refusedMove(draft, "COMPLETED");
        refusedMove(open, "DRAFT");
        refusedMove(open, "COMPLETED");
        assertThat(update("update campaigns set state = 'CLOSED', closed_at = now() where id = ?", open)).isOne();
        refusedMove(open, "OPEN");
        refusedMove(open, "DRAFT");
        assertThatThrownBy(() -> update("update campaigns set state = 'COMPLETED' where id = ?", open))
                .rootCause().hasMessageContaining("only the system completes a campaign");
        signInAs(admin);
        assertThatThrownBy(() -> update("update campaigns set state = 'COMPLETED' where id = ?", open))
                .rootCause().hasMessageContaining("only the system completes a campaign");
        RlsContext.asSystem(tx, () -> jdbc.update("update campaigns set state = 'COMPLETED' where id = ?", open));
        signInAs(owner);
        refusedMove(open, "CLOSED");
    }

    @Test
    @DisplayName("PRD C1: the lists of a campaign are locked once it is open, even for its owner")
    void listsAreLockedOnceOpen() {
        signInAs(owner);

        assertThat(update("delete from campaign_platforms where campaign_id = ?", open)).isZero();
        assertThat(update("update campaign_niches set niche_id = 'tech' where campaign_id = ?", open)).isZero();
        assertThatThrownBy(() -> update("insert into campaign_deliverable_types (campaign_id, deliverable_type) values (?, 'STORY')", open))
                .rootCause().hasMessageContaining("row-level security");
    }

    @Test
    @DisplayName("PRD C1: budgets, dates, niches and a published campaign's required fields are checked by the database")
    void databaseChecks() {
        signInAs(owner);

        refusedBy("campaigns_budget_order", "update campaigns set budget_min = 500, budget_max = 400 where id = ?", draft);
        refusedBy("budget_min_check", "update campaigns set budget_min = 0 where id = ?", draft);
        refusedBy("follower_min_check", "update campaigns set follower_min = -1 where id = ?", draft);
        refusedBy("campaigns_dates_order",
                "update campaigns set application_deadline = '2027-03-20', content_due_date = '2027-03-19' where id = ?", draft);
        refusedBy("campaigns_published_complete", "update campaigns set brief = null where id = ?", open);
        refusedBy("campaigns_closed_at", "update campaigns set state = 'CLOSED' where id = ?", open);
        refusedBy("position_check", "insert into campaign_niches (campaign_id, position, niche_id) values (?, 3, 'tech')", draft);
        refusedBy("campaign_niches_distinct", "insert into campaign_niches (campaign_id, position, niche_id) values (?, 1, 'food')", draft);

        UUID bare = jdbc.queryForObject("select gen_random_uuid()", UUID.class);
        update("insert into campaigns (id, brand_profile_id, title) values (?, ?, 'Bare')", bare, ownerProfile);
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> publish(bare)))
                .rootCause().hasMessageContaining("needs a platform, a deliverable type and a niche");
    }

    private void refusedMove(UUID id, String state) {
        assertThatThrownBy(() -> update("update campaigns set state = ? where id = ?", state, id))
                .rootCause().hasMessageContaining("a campaign cannot move from");
    }

    private void refusedBy(String constraint, String sql, Object... args) {
        assertThatThrownBy(() -> update(sql, args)).rootCause().hasMessageContaining(constraint);
    }

    private void publish(UUID id) {
        jdbc.update("""
                update campaigns set state = 'OPEN', published_at = now(), brief = 'Brief', budget_min = 100000,
                       budget_max = 200000, application_deadline = '2027-03-20', content_due_date = '2027-03-30'
                where id = ?
                """, id);
    }

    private UUID newCampaign(String title) {
        return RlsContext.asSystem(tx, () -> {
            UUID id = jdbc.queryForObject("insert into campaigns (brand_profile_id, title) values (?, ?) returning id",
                    UUID.class, ownerProfile, title);
            jdbc.update("insert into campaign_platforms (campaign_id, platform) values (?, 'INSTAGRAM')", id);
            jdbc.update("insert into campaign_deliverable_types (campaign_id, deliverable_type) values (?, 'REEL')", id);
            jdbc.update("insert into campaign_niches (campaign_id, position, niche_id) values (?, 0, 'food')", id);
            return id;
        });
    }

    private UUID brandProfile(User user) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "insert into brand_profiles (user_id, name) values (?, 'Rls brand') returning id", UUID.class, user.getId()));
    }

    private void setAccount(String review, String status) {
        RlsContext.asSystem(tx, () -> jdbc.update("update users set review_status = ?, status = ? where id = ?",
                review, status, owner.getId()));
    }

    private Integer count(String table, UUID campaignId) {
        return tx.execute(s -> jdbc.queryForObject(
                "select count(*) from " + table + " where campaign_id = ?", Integer.class, campaignId));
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
