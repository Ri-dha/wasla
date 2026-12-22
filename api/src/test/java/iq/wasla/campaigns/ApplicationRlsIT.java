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

/** NFR-03, FR-03, FR-11, FR-13, FR-14: row-level security and the database rules on applications (V012, V013, V016). */
class ApplicationRlsIT extends IntegrationTest {

    private static final String[] LISTS = {"campaign_platforms", "campaign_deliverable_types", "campaign_niches"};

    @Autowired
    UserRepository users;

    @Autowired
    ApplicationRepository applications;

    @Autowired
    CampaignRepository campaigns;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    User brand;
    User otherBrand;
    User creator;
    User otherCreator;
    User admin;
    UUID creatorProfile;
    UUID otherCreatorProfile;
    UUID campaign;
    UUID otherCampaign;
    UUID application;
    UUID otherApplication;

    @BeforeEach
    void createApplications() {
        brand = newUser(UserRole.BRAND);
        otherBrand = newUser(UserRole.BRAND);
        creator = newUser(UserRole.CREATOR);
        otherCreator = newUser(UserRole.CREATOR);
        admin = newUser(UserRole.ADMIN);
        creatorProfile = creatorProfile(creator);
        otherCreatorProfile = creatorProfile(otherCreator);
        campaign = openCampaign(brand);
        otherCampaign = openCampaign(otherBrand);
        application = apply(campaign, creatorProfile);
        otherApplication = apply(otherCampaign, otherCreatorProfile);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("NFR-03, FR-03: a creator reads their own application and not another creator's")
    void creatorReadsOnlyTheirOwn() {
        signInAs(creator);

        assertThat(applications.findById(application)).isPresent();
        assertThat(applications.findById(otherApplication)).isEmpty();
        assertThat(applications.findAll()).extracting(Application::getId).containsExactly(application);
        assertThat(update("update applications set pitch = 'Hacked' where id = ?", otherApplication)).isZero();
    }

    @Test
    @DisplayName("NFR-03, FR-03: a brand reads and decides on the applications on its own campaigns, not on another brand's")
    void brandReadsItsCampaignsApplications() {
        UUID second = apply(campaign, otherCreatorProfile);
        signInAs(brand);

        assertThat(applications.findAll()).extracting(Application::getId).containsExactlyInAnyOrder(application, second);
        assertThat(applications.findById(otherApplication)).isEmpty();
        for (String state : new String[] {"SHORTLISTED", "ACCEPTED", "REJECTED"}) {
            assertThat(update("update applications set state = ? where id = ?", state, otherApplication)).isZero();
        }
        assertThat(update("update applications set seen_by_brand = true where id = ?", otherApplication)).isZero();
        assertThat(update("delete from applications where id = ?", application)).isZero();
        assertThatThrownBy(() -> update(
                "insert into applications (campaign_id, creator_profile_id, state, origin) values (?, ?, 'INVITED', 'INVITATION')",
                otherCampaign, creatorProfile)).rootCause().hasMessageContaining("row-level security");
    }

    @Test
    @DisplayName("FR-13: a brand shortlists and takes off the shortlist, accepts or rejects from applied or shortlisted, and nothing else")
    void brandMovesOnlyAsTheGuardAllows() {
        UUID second = apply(campaign, otherCreatorProfile);
        signInAs(brand);

        assertThat(update("update applications set state = 'SHORTLISTED' where id = ?", application)).isOne();
        assertThat(update("update applications set state = 'APPLIED' where id = ?", application)).isOne();
        for (String state : new String[] {"WITHDRAWN", "INVITED", "DECLINED"}) {
            assertThatThrownBy(() -> update("update applications set state = ? where id = ?", state, application))
                    .rootCause().hasMessageContaining("a brand cannot move an application from APPLIED to " + state);
        }
        assertThat(update("update applications set state = 'SHORTLISTED' where id = ?", application)).isOne();
        assertThat(update("update applications set state = 'ACCEPTED', decided_at = now() where id = ?", application)).isOne();
        assertThat(update("update applications set state = 'REJECTED', decided_at = now() where id = ?", second)).isOne();

        for (String state : new String[] {"APPLIED", "SHORTLISTED", "REJECTED", "WITHDRAWN"}) {
            assertThatThrownBy(() -> update("update applications set state = ? where id = ?", state, application))
                    .rootCause().hasMessageContaining("a brand cannot move an application from ACCEPTED to " + state);
        }
        for (String state : new String[] {"APPLIED", "SHORTLISTED", "ACCEPTED"}) {
            assertThatThrownBy(() -> update("update applications set state = ? where id = ?", state, second))
                    .rootCause().hasMessageContaining("a brand cannot move an application from REJECTED to " + state);
        }

        asSystem("update applications set state = 'WITHDRAWN' where id = ?", second);
        assertThatThrownBy(() -> update("update applications set state = 'ACCEPTED' where id = ?", second))
                .rootCause().hasMessageContaining("a brand cannot move an application from WITHDRAWN to ACCEPTED");
    }

    @Test
    @DisplayName("FR-13: a brand marks its applications as seen and changes nothing else on them")
    void brandMarksSeenAndEditsNothing() {
        signInAs(brand);

        assertThat(update("update applications set seen_by_brand = true where campaign_id = ?", campaign)).isOne();
        assertThatThrownBy(() -> update("update applications set seen_by_brand = false where id = ?", application))
                .rootCause().hasMessageContaining("cannot become unseen");
        assertThatThrownBy(() -> update("update applications set decided_at = now() where id = ?", application))
                .rootCause().hasMessageContaining("the decision time changes only with the state");
        for (String change : new String[] {"pitch = 'Hacked'", "proposed_price = 1", "applied_at = now()"}) {
            assertThatThrownBy(() -> update("update applications set " + change + " where id = ?", application))
                    .rootCause().hasMessageContaining("a brand changes only an application's state");
        }
        assertThatThrownBy(() -> update(
                "update applications set state = 'ACCEPTED', proposed_price = 1 where id = ?", application))
                .rootCause().hasMessageContaining("a brand changes only an application's state");
        assertThatThrownBy(() -> update("update applications set campaign_id = ? where id = ?", otherCampaign, application))
                .rootCause().hasMessageContaining("cannot change");
    }

    @Test
    @DisplayName("FR-11: a creator cannot accept, shortlist or edit their own application by SQL")
    void creatorCannotDecideTheirOwn() {
        signInAs(creator);

        for (String state : new String[] {"ACCEPTED", "SHORTLISTED", "REJECTED", "INVITED", "DECLINED"}) {
            assertThatThrownBy(() -> update("update applications set state = ? where id = ?", state, application))
                    .rootCause().hasMessageContaining("a creator cannot move an application from APPLIED to " + state);
        }
        assertThatThrownBy(() -> update("update applications set pitch = 'Better pitch' where id = ?", application))
                .rootCause().hasMessageContaining("a creator cannot move an application from APPLIED to APPLIED");
        assertThatThrownBy(() -> update("update applications set seen_by_brand = true where id = ?", application))
                .rootCause().hasMessageContaining("a creator cannot move an application");
        assertThatThrownBy(() -> update("update applications set campaign_id = ? where id = ?", otherCampaign, application))
                .rootCause().hasMessageContaining("cannot change");
        assertThatThrownBy(() -> update("update applications set origin = 'INVITATION' where id = ?", application))
                .rootCause().hasMessageContaining("cannot change");
        assertThat(update("delete from applications where id = ?", application)).isZero();
    }

    @Test
    @DisplayName("FR-11: a creator withdraws from applied or shortlisted and sends a withdrawn application again, nothing else")
    void creatorWithdrawsAndAppliesAgain() {
        signInAs(creator);

        assertThatThrownBy(() -> update(
                "update applications set state = 'WITHDRAWN', decided_at = now(), proposed_price = 1 where id = ?", application))
                .rootCause().hasMessageContaining("withdrawing changes nothing but the state");
        assertThat(update("update applications set state = 'WITHDRAWN', decided_at = now() where id = ?", application)).isOne();
        assertThatThrownBy(() -> update("update applications set state = 'ACCEPTED' where id = ?", application))
                .rootCause().hasMessageContaining("a creator cannot move an application from WITHDRAWN to ACCEPTED");
        assertThatThrownBy(() -> update("update applications set state = 'APPLIED' where id = ?", application))
                .rootCause().hasMessageContaining("sent again as new");
        assertThat(update("""
                update applications set state = 'APPLIED', decided_at = null, pitch = 'Again', proposed_price = 300000,
                       applied_at = now() where id = ?
                """, application)).isOne();

        asSystem("update applications set state = 'SHORTLISTED' where id = ?", application);
        assertThat(update("update applications set state = 'WITHDRAWN', decided_at = now() where id = ?", application)).isOne();

        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where id = ?", campaign);
        assertThatThrownBy(() -> update(
                "update applications set state = 'APPLIED', decided_at = null where id = ?", application))
                .rootCause().hasMessageContaining("to an open campaign");
    }

    @Test
    @DisplayName("NFR-03, FR-14: a brand invites only to its own open campaign, a creator it can see, with an empty invitation, once")
    void brandInvitesOnlyToItsOwnOpenCampaign() {
        UUID invitee = creatorProfile(newUser(UserRole.CREATOR));
        signInAs(brand);
        String invite = "insert into applications (campaign_id, creator_profile_id, state, origin, seen_by_brand) values (?, ?, ?, ?, true)";

        assertThatThrownBy(() -> update(invite, otherCampaign, invitee, "INVITED", "INVITATION"))
                .rootCause().hasMessageContaining("row-level security");
        for (String[] wrong : new String[][] {{"INVITED", "APPLICATION"}, {"APPLIED", "INVITATION"}, {"ACCEPTED", "INVITATION"}}) {
            assertThatThrownBy(() -> update(invite, campaign, invitee, wrong[0], wrong[1]))
                    .rootCause().hasMessageContaining("row-level security");
        }
        for (String filled : new String[] {"pitch, proposed_price) values (?, ?, 'INVITED', 'INVITATION', 'Hi', null)",
                "pitch, proposed_price) values (?, ?, 'INVITED', 'INVITATION', '', 1)",
                "pitch, decided_at) values (?, ?, 'INVITED', 'INVITATION', '', now())"}) {
            assertThatThrownBy(() -> update(
                    "insert into applications (campaign_id, creator_profile_id, state, origin, " + filled, campaign, invitee))
                    .rootCause().hasMessageContaining("row-level security");
        }
        UUID closed = openCampaign(brand);
        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where id = ?", closed);
        assertThatThrownBy(() -> update(invite, closed, invitee, "INVITED", "INVITATION"))
                .rootCause().hasMessageContaining("row-level security");
        asSystem("update users set status = 'SUSPENDED' where id = ?", otherCreator.getId());
        assertThatThrownBy(() -> update(invite, campaign, otherCreatorProfile, "INVITED", "INVITATION"))
                .rootCause().hasMessageContaining("row-level security");

        assertThat(update(invite, campaign, invitee, "INVITED", "INVITATION")).isOne();
        assertThatThrownBy(() -> update(invite, campaign, invitee, "INVITED", "INVITATION"))
                .rootCause().hasMessageContaining("applications_campaign_creator_key");
    }

    @Test
    @DisplayName("NFR-03, FR-14: only the invited creator accepts or declines; the brand, another creator and an admin cannot")
    void onlyTheInvitedCreatorAnswers() {
        UUID invitation = invite(campaign, otherCreatorProfile);
        String accept = "update applications set state = 'ACCEPTED', proposed_price = 250000, decided_at = now() where id = ?";
        String decline = "update applications set state = 'DECLINED', decided_at = now() where id = ?";

        signInAs(brand);
        for (String state : new String[] {"ACCEPTED", "DECLINED", "APPLIED", "SHORTLISTED", "REJECTED", "WITHDRAWN"}) {
            assertThatThrownBy(() -> update("update applications set state = ?, decided_at = now() where id = ?", state, invitation))
                    .rootCause().hasMessageContaining("a brand cannot move an application from INVITED to " + state);
        }
        assertThatThrownBy(() -> update(accept, invitation))
                .rootCause().hasMessageContaining("a brand changes only an application's state");
        signInAs(creator);
        assertThat(update(accept, invitation)).isZero();
        assertThat(update(decline, invitation)).isZero();
        signInAs(admin);
        assertThat(update(accept, invitation)).isZero();
        assertThat(update(decline, invitation)).isZero();

        signInAs(otherCreator);
        assertThat(update(accept, invitation)).isOne();
        UUID second = invite(otherCampaign, creatorProfile);
        signInAs(creator);
        assertThat(update(decline, second)).isOne();
    }

    @Test
    @DisplayName("FR-14: an invitation is accepted with a price while the campaign is open, or declined, and nothing else changes with it")
    void creatorAnswersOnlyAsTheGuardAllows() {
        UUID invitation = invite(campaign, otherCreatorProfile);
        signInAs(otherCreator);

        for (String state : new String[] {"APPLIED", "SHORTLISTED", "REJECTED", "WITHDRAWN"}) {
            assertThatThrownBy(() -> update("update applications set state = ? where id = ?", state, invitation))
                    .rootCause().hasMessageContaining("a creator cannot move an application from INVITED to " + state);
        }
        assertThatThrownBy(() -> update("update applications set state = 'ACCEPTED', decided_at = now() where id = ?", invitation))
                .rootCause().hasMessageContaining("accepted with a price");
        assertThatThrownBy(() -> update(
                "update applications set state = 'ACCEPTED', proposed_price = 1, decided_at = now(), pitch = 'Hi' where id = ?",
                invitation)).rootCause().hasMessageContaining("accepting an invitation changes only the state and the price");
        assertThatThrownBy(() -> update(
                "update applications set state = 'DECLINED', decided_at = now(), proposed_price = 1 where id = ?", invitation))
                .rootCause().hasMessageContaining("declining changes nothing but the state");

        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where id = ?", campaign);
        assertThatThrownBy(() -> update(
                "update applications set state = 'ACCEPTED', proposed_price = 250000, decided_at = now() where id = ?", invitation))
                .rootCause().hasMessageContaining("while the campaign is open");
        assertThat(update("update applications set state = 'DECLINED', decided_at = now() where id = ?", invitation)).isOne();
    }

    @Test
    @DisplayName("FR-14: after a decline the creator alone may apply while the campaign is open; the brand can never invite again")
    void declinedBecomesAnApplicationOnlyByTheCreator() {
        UUID invitation = invite(campaign, otherCreatorProfile);
        asSystem("update applications set state = 'DECLINED', decided_at = now() where id = ?", invitation);
        String send = "update applications set state = 'APPLIED', decided_at = null, seen_by_brand = false, pitch = 'Pitch',"
                + " proposed_price = 300000, applied_at = now() where id = ?";

        signInAs(brand);
        for (String state : new String[] {"INVITED", "APPLIED", "ACCEPTED"}) {
            assertThatThrownBy(() -> update("update applications set state = ?, decided_at = null where id = ?", state, invitation))
                    .rootCause().hasMessageContaining("a brand cannot move an application from DECLINED to " + state);
        }
        assertThat(update("delete from applications where id = ?", invitation)).isZero();
        assertThatThrownBy(() -> update(
                "insert into applications (campaign_id, creator_profile_id, state, origin) values (?, ?, 'INVITED', 'INVITATION')",
                campaign, otherCreatorProfile)).rootCause().hasMessageContaining("applications_campaign_creator_key");

        signInAs(otherCreator);
        for (String state : new String[] {"INVITED", "ACCEPTED"}) {
            assertThatThrownBy(() -> update("update applications set state = ? where id = ?", state, invitation))
                    .rootCause().hasMessageContaining("a creator cannot move an application from DECLINED to " + state);
        }
        assertThat(update(send, invitation)).isOne();

        UUID closed = openCampaign(brand);
        UUID late = invite(closed, otherCreatorProfile);
        asSystem("update applications set state = 'DECLINED', decided_at = now() where id = ?", late);
        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where id = ?", closed);
        assertThatThrownBy(() -> update(send, late)).rootCause().hasMessageContaining("to an open campaign");
    }

    @Test
    @DisplayName("FR-11, FR-12: a creator adds only their own application, as applied, once, to an open campaign")
    void creatorInsertsOnlyTheirOwn() {
        signInAs(creator);
        String insert = "insert into applications (campaign_id, creator_profile_id, state, origin, pitch, proposed_price)"
                + " values (?, ?, ?, ?, 'Pitch', 250000)";

        assertThatThrownBy(() -> update(insert, otherCampaign, otherCreatorProfile, "APPLIED", "APPLICATION"))
                .rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> update(insert, otherCampaign, creatorProfile, "ACCEPTED", "APPLICATION"))
                .rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> update(insert, otherCampaign, creatorProfile, "APPLIED", "INVITATION"))
                .rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> update(insert, campaign, creatorProfile, "APPLIED", "APPLICATION"))
                .rootCause().hasMessageContaining("applications_campaign_creator_key");

        UUID closed = openCampaign(brand);
        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where id = ?", closed);
        assertThatThrownBy(() -> update(insert, closed, creatorProfile, "APPLIED", "APPLICATION"))
                .rootCause().hasMessageContaining("row-level security");

        assertThat(update(insert, otherCampaign, creatorProfile, "APPLIED", "APPLICATION")).isOne();
    }

    @Test
    @DisplayName("FR-03, PRD C4: a creator still reads a closed campaign they applied to, with its lists, and no other closed campaign")
    void creatorKeepsReadingACampaignTheyAppliedTo() {
        asSystem("update campaigns set state = 'CLOSED', closed_at = now() where id in (?, ?)", campaign, otherCampaign);

        signInAs(creator);
        assertThat(campaigns.findById(campaign)).isPresent();
        assertThat(campaigns.findById(otherCampaign)).isEmpty();
        for (String table : LISTS) {
            assertThat(count(table, campaign)).isOne();
            assertThat(count(table, otherCampaign)).isZero();
        }
        assertThat(update("update campaigns set title = 'Hacked' where id = ?", campaign)).isZero();

        signInAs(otherCreator);
        assertThat(campaigns.findById(campaign)).isEmpty();
        assertThat(campaigns.findById(otherCampaign)).isPresent();
    }

    @Test
    @DisplayName("FR-03: an application still lets its creator read the campaign once the brand is suspended")
    void applicationOutlivesTheBrandsVisibility() {
        asSystem("update users set status = 'SUSPENDED' where id = ?", brand.getId());

        signInAs(creator);
        assertThat(campaigns.findById(campaign)).isPresent();
        signInAs(otherCreator);
        assertThat(campaigns.findById(campaign)).isEmpty();
    }

    @Test
    @DisplayName("NFR-03: an admin reads every application and changes none; a request with no user reads nothing")
    void adminReadsAllAnonymousNothing() {
        assertThat(applications.findAll()).isEmpty();

        signInAs(admin);
        assertThat(applications.findById(application)).isPresent();
        assertThat(applications.findById(otherApplication)).isPresent();
        assertThat(update("update applications set state = 'REJECTED' where id = ?", application)).isZero();
    }

    @Test
    @DisplayName("FR-11: the pitch length, the price and the states are checked by the database")
    void databaseChecks() {
        refusedBy("pitch_check", "update applications set pitch = repeat('p', 1001) where id = ?", application);
        refusedBy("proposed_price_check", "update applications set proposed_price = 0 where id = ?", application);
        refusedBy("state_check", "update applications set state = 'MAYBE' where id = ?", application);
        refusedBy("origin_check", "insert into applications (campaign_id, creator_profile_id, origin) values (?, ?, 'GIFT')",
                otherCampaign, creatorProfile);
    }

    private void refusedBy(String constraint, String sql, Object... args) {
        assertThatThrownBy(() -> asSystem(sql, args)).rootCause().hasMessageContaining(constraint);
    }

    private UUID apply(UUID campaignId, UUID profileId) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("""
                insert into applications (campaign_id, creator_profile_id, pitch, proposed_price)
                values (?, ?, 'Pitch', 250000) returning id
                """, UUID.class, campaignId, profileId));
    }

    private UUID invite(UUID campaignId, UUID profileId) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("""
                insert into applications (campaign_id, creator_profile_id, state, origin, seen_by_brand)
                values (?, ?, 'INVITED', 'INVITATION', true) returning id
                """, UUID.class, campaignId, profileId));
    }

    private UUID openCampaign(User owner) {
        return RlsContext.asSystem(tx, () -> {
            UUID profile = jdbc.queryForObject("""
                    insert into brand_profiles (user_id, name) values (?, 'Rls brand')
                    on conflict (user_id) do update set name = excluded.name returning id
                    """, UUID.class, owner.getId());
            UUID id = jdbc.queryForObject("""
                    insert into campaigns (brand_profile_id, title, brief, budget_min, budget_max, application_deadline, content_due_date)
                    values (?, 'Rls campaign', 'Brief', 100000, 200000, '2027-03-20', '2027-03-30') returning id
                    """, UUID.class, profile);
            jdbc.update("insert into campaign_platforms (campaign_id, platform) values (?, 'INSTAGRAM')", id);
            jdbc.update("insert into campaign_deliverable_types (campaign_id, deliverable_type) values (?, 'REEL')", id);
            jdbc.update("insert into campaign_niches (campaign_id, position, niche_id) values (?, 0, 'food')", id);
            jdbc.update("update campaigns set state = 'OPEN', published_at = now() where id = ?", id);
            return id;
        });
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

    private Integer count(String table, UUID campaignId) {
        return tx.execute(s -> jdbc.queryForObject(
                "select count(*) from " + table + " where campaign_id = ?", Integer.class, campaignId));
    }

    private Integer update(String sql, Object... args) {
        return tx.execute(s -> jdbc.update(sql, args));
    }

    private User newUser(UserRole role) {
        User user = RlsContext.asSystem(tx, () -> users.save(
                new User("rls-" + UUID.randomUUID() + "@example.com", "{noop}x", role, "Rls " + role, UiLocale.en)));
        RlsContext.asSystem(tx, () -> jdbc.update("update users set review_status = 'APPROVED' where id = ?", user.getId()));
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
