package iq.wasla.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import jakarta.servlet.http.Cookie;

import iq.wasla.AccountIntegrationTest;
import iq.wasla.common.storage.ObjectStorage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** THE-38 N-11, PRD Privacy, NFR-06: a user deletes their own account. */
class DeleteAccountIT extends AccountIntegrationTest {

    @Autowired
    ObjectStorage storage;

    @Test
    @DisplayName("NFR-06: deletion is refused with active_deals while a deal is negotiating, active, in review or disputed, for either side")
    void refusedWhileADealIsInProgress() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String dealId = dealBetween(brand, creator);

        deletePreview(creator).andExpect(status().isOk()).andExpect(jsonPath("$.activeDeals").value(1));
        refused(deleteAccount(creator, PASSWORD), 409, "active_deals");
        refused(deleteAccount(brand, PASSWORD), 409, "active_deals");
        lock(brand, creator, dealId);
        refused(deleteAccount(creator, PASSWORD), 409, "active_deals");
        submit(creator, deliverable(dealId, 1)).andExpect(status().isOk());
        assertThat(dealState(dealId)).isEqualTo("IN_REVIEW");
        refused(deleteAccount(brand, PASSWORD), 409, "active_deals");
        asSystem("update deals set state = 'DISPUTED', state_before_dispute = 'IN_REVIEW' where id = ?::uuid", dealId);
        refused(deleteAccount(creator, PASSWORD), 409, "active_deals");
        refused(deleteAccount(brand, PASSWORD), 409, "active_deals");

        me(creator).andExpect(status().isOk()).andExpect(jsonPath("$.email").value(emailOf(creator)));
        assertThat(one("select status from users where id = ?::uuid", String.class, brand.id())).isEqualTo("ACTIVE");
        verify(mailer, never()).sendAccountDeleted(any(), any(), any(), any());
    }

    @Test
    @DisplayName("NFR-06: a wrong password deletes nothing, and an admin account is not deleted from Settings")
    void wrongPasswordAndAdminAreRefused() throws Exception {
        Account creator = approved("CREATOR", "Ali Eats");

        refused(deleteAccount(creator, "not my password"), 403, "invalid_credentials");
        refused(deleteAccount(creator, ""), 400, "validation_failed");
        mvc.perform(get("/api/v1/me/delete-preview")).andExpect(status().isUnauthorized());
        me(creator).andExpect(status().isOk());

        Account admin = new Account(null, adminAuth());
        refused(deleteAccount(admin, PASSWORD), 403, "not_allowed");
        assertThat(one("select count(*) from users where role = 'ADMIN' and status = 'DELETED'", Integer.class)).isZero();
    }

    @Test
    @DisplayName("NFR-06, FR-03: a deleted brand cannot sign in, its open work is closed, and the creator still reads the deal, its payments, messages and files with the brand's name")
    void brandIsEmptiedAndTheOtherSideKeepsTheDeal() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account applicant = approved("CREATOR", "Sara Travels");
        String brandEmail = emailOf(brand);
        Cookie session = session(brand);

        String dealCampaign = campaign(brand, new Spec());
        String dealId = dealBetween(brand, creator, dealCampaign, 250_000);
        lock(brand, creator, dealId);
        String attachment = uploaded(brand, "MESSAGE_ATTACHMENT");
        sent(brand, dealId, "Here is the brief.", attachment);
        deliver(brand, creator, dealId);
        String receipt = uploaded(brand, "PAYMENT_RECEIPT");
        markPaid(brand, payment(dealId, 1), "ZC-1", receipt).andExpect(status().isOk());
        confirm(creator, payment(dealId, 1)).andExpect(status().isOk());
        pay(brand, creator, payment(dealId, 2));
        assertThat(dealState(dealId)).isEqualTo("COMPLETED");

        Spec open = new Spec();
        open.title = "Still open";
        String openCampaign = campaign(brand, open);
        String waiting = applied(applicant, openCampaign);
        String invitation = invited(brand, openCampaign, creator);
        Spec draft = new Spec();
        draft.state = "DRAFT";
        String draftCampaign = campaign(brand, draft);
        String logo = uploaded(brand, "LOGO");
        String documentKey = one("select object_key from files where owner_id = ?::uuid and purpose = 'ACCOUNT_DOCUMENT'",
                String.class, brand.id());
        assertThat(storage.get(documentKey)).isPresent();
        String brandProfile = brandProfileId(brand);

        deletePreview(brand).andExpect(status().isOk())
                .andExpect(jsonPath("$.activeDeals").value(0)).andExpect(jsonPath("$.openCampaigns").value(2))
                .andExpect(jsonPath("$.draftCampaigns").value(1)).andExpect(jsonPath("$.applicantsToReject").value(1))
                .andExpect(jsonPath("$.invitationsToWithdraw").value(1))
                .andExpect(jsonPath("$.applicationsToWithdraw").value(0)).andExpect(jsonPath("$.invitationsToDecline").value(0));

        deleteAccount(brand, PASSWORD).andExpect(status().isNoContent());

        // Gone: the session, the address, the password, the name, the document and the picture.
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, brand.auth())).andExpect(status().isUnauthorized());
        refresh(session).andExpect(status().isUnauthorized());
        refused(login(brandEmail, PASSWORD), 401, "invalid_credentials");
        assertThat(one("select status || '|' || display_name || '|' || (password_hash is null) || '|' || (email like 'deleted-%@deleted.wasla.invalid')"
                + " || '|' || (deleted_at is not null) from users where id = ?::uuid", String.class, brand.id()))
                .isEqualTo("DELETED|Deleted account|true|true|true");
        assertThat(one("select count(*) from files where owner_id = ?::uuid and purpose in ('ACCOUNT_DOCUMENT', 'LOGO')",
                Integer.class, brand.id())).isZero();
        assertThat(one("select count(*) from files where id = ?::uuid", Integer.class, logo)).isZero();
        assertThat(storage.get(documentKey)).isEmpty();
        assertThat(one("select (select count(*) from account_documents where user_id = ?::uuid)"
                + " + (select count(*) from refresh_tokens where user_id = ?::uuid)"
                + " + (select count(*) from notifications where user_id = ?::uuid)", Integer.class,
                brand.id(), brand.id(), brand.id())).isZero();
        assertThat(one("select name || '|' || deleted from brand_profiles where id = ?::uuid", String.class, brandProfile))
                .isEqualTo("Deleted account|true");
        verify(mailer).sendAccountDeleted(eq(brandEmail), eq("Zain Cafe"), eq(UiLocale.en), eq("http://localhost:3000/en"));
        assertThat(audit("user", brand.id())).extracting("action").contains("account_deleted");

        // Closed: the open campaigns, the draft, the applicant still waiting.
        assertThat(campaignState(openCampaign)).isEqualTo("CLOSED");
        assertThat(campaignState(dealCampaign)).isEqualTo("COMPLETED");
        assertThat(one("select count(*) from campaigns where id = ?::uuid", Integer.class, draftCampaign)).isZero();
        assertThat(one("select state from applications where id = ?::uuid", String.class, waiting)).isEqualTo("REJECTED");
        // The invitation the brand sent is gone from the creator's list.
        assertThat(one("select state from applications where id = ?::uuid", String.class, invitation)).isEqualTo("DECLINED");
        mvc.perform(get("/api/v1/me/applications").header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.invitations", hasSize(0)));
        assertThat(one("select count(*) from notifications where user_id = ?::uuid and kind = 'application_rejected'",
                Integer.class, applicant.id())).isOne();
        assertThat(audit("campaign", openCampaign)).extracting("action").contains("closed_on_account_deletion");

        // Kept for the other side, with the name the brand had.
        deal(creator, dealId).andExpect(status().isOk())
                .andExpect(jsonPath("$.deal.state").value("completed"))
                .andExpect(jsonPath("$.brand.name").value("Zain Cafe")).andExpect(jsonPath("$.brand.deleted").value(true))
                .andExpect(jsonPath("$.creator.displayName").value("Ali Eats")).andExpect(jsonPath("$.creator.deleted").value(false))
                .andExpect(jsonPath("$.payments", hasSize(2))).andExpect(jsonPath("$.payments[0].reference").value("ZC-1"))
                .andExpect(jsonPath("$.deliverables", hasSize(1)));
        myDeals(creator).andExpect(jsonPath("$.rows[0].brand.name").value("Zain Cafe"));
        payments(creator).andExpect(status().isOk()).andExpect(jsonPath("$.rows", hasSize(2)))
                .andExpect(jsonPath("$.rows[0].brand.name").value("Zain Cafe"));
        mvc.perform(get("/api/v1/me/payments.csv").header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Zain Cafe")));
        messages(creator, dealId, "limit", "100").andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[?(@.kind == 'user')].authorName").value("Zain Cafe"))
                .andExpect(jsonPath("$.messages[?(@.kind == 'user')].body").value("Here is the brief."));
        file(creator, receipt).andExpect(status().isOk());
        file(creator, attachment).andExpect(status().isOk());

        // Everywhere else the brand is a deleted account with no name.
        mvc.perform(get("/api/v1/brands/" + brandProfile).header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/me/applications").header(HttpHeaders.AUTHORIZATION, applicant.auth()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rows[0].brand.name").value(""))
                .andExpect(jsonPath("$.rows[0].brand.deleted").value(true))
                .andExpect(content().string(not(containsString("Zain Cafe"))));
        detail(applicant, openCampaign).andExpect(status().isOk()).andExpect(jsonPath("$.brand.name").value(""))
                .andExpect(jsonPath("$.brand.deleted").value(true));

        // The address is free again.
        signUpWith(brandEmail, "BRAND", "Zain Cafe again").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("NFR-06, FR-03: a deleted creator is gone from search and the public page, their applications are withdrawn, and the brand still reads the deal with their name")
    void creatorIsEmptiedAndGoneFromSearch() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        niches(creator, "food");
        asSystem("insert into creator_profile_languages (creator_profile_id, language_id) select ?::uuid, id from languages limit 1",
                creatorProfileId(creator));
        asSystem("insert into rate_cards (creator_profile_id, platform, format, price) values (?::uuid, 'INSTAGRAM', 'REEL', 100000)",
                creatorProfileId(creator));
        String profile = creatorProfileId(creator);
        String handle = one("select public_handle from creator_profiles where id = ?::uuid", String.class, profile);
        asSystem("insert into saved_creators (brand_profile_id, creator_profile_id) values (?::uuid, ?::uuid) on conflict do nothing",
                brandProfileId(brand), profile);

        String dealId = dealBetween(brand, creator);
        cancel(creator, dealId).andExpect(status().isOk());
        Spec second = new Spec();
        second.title = "Second campaign";
        String secondCampaign = campaign(brand, second);
        String waiting = applied(creator, secondCampaign);
        Spec third = new Spec();
        third.title = "Third campaign";
        String invitation = invited(brand, campaign(brand, third), creator);

        mvc.perform(get("/api/v1/public/creators/" + handle)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/creators").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(content().string(containsString(profile)));
        deletePreview(creator).andExpect(jsonPath("$.activeDeals").value(0))
                .andExpect(jsonPath("$.applicationsToWithdraw").value(1)).andExpect(jsonPath("$.invitationsToDecline").value(1))
                .andExpect(jsonPath("$.openCampaigns").value(0));

        deleteAccount(creator, PASSWORD).andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/public/creators/" + handle)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/creators").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isOk()).andExpect(content().string(not(containsString(profile))));
        mvc.perform(get("/api/v1/creators/" + profile).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/me/saved-creators").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isOk()).andExpect(content().string(not(containsString(profile))));
        assertThat(one("select state from applications where id = ?::uuid", String.class, waiting)).isEqualTo("WITHDRAWN");
        assertThat(one("select state from applications where id = ?::uuid", String.class, invitation)).isEqualTo("DECLINED");
        applicants(brand, secondCampaign).andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(0)));
        assertThat(one("select display_name || '|' || deleted || '|' || (bio is null) || '|' || (public_handle <> ?) || '|' || public_profile_enabled"
                + " from creator_profiles where id = ?::uuid", String.class, handle, profile))
                .isEqualTo("Deleted account|true|true|true|false");
        assertThat(one("select (select count(*) from rate_cards where creator_profile_id = ?::uuid)"
                + " + (select count(*) from creator_profile_niches where creator_profile_id = ?::uuid)"
                + " + (select count(*) from creator_profile_languages where creator_profile_id = ?::uuid)"
                + " + (select count(*) from saved_creators where creator_profile_id = ?::uuid)", Integer.class,
                profile, profile, profile, profile)).isZero();

        deal(brand, dealId).andExpect(status().isOk()).andExpect(jsonPath("$.deal.state").value("cancelled"))
                .andExpect(jsonPath("$.creator.displayName").value("Ali Eats"))
                .andExpect(jsonPath("$.creator.deleted").value(true));
        // The notice of the declined invitation was written with the name; older notices lost it.
        assertThat(one("select count(*) from notifications where user_id = ?::uuid and kind = 'application_received'"
                + " and jsonb_exists(params, 'actorName')", Integer.class, brand.id())).isZero();
        verify(mailer).sendAccountDeleted(anyString(), eq("Ali Eats"), eq(UiLocale.en), anyString());
    }

    @Test
    @DisplayName("NFR-03: what is left of a deleted account is read only by the other party of its deals and by admins")
    void remainingRowsAreReadByTheOtherPartyAndAdmins() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account stranger = approved("BRAND", "Other Brand");
        String dealId = activeDeal(brand, creator);
        sent(creator, dealId, "On it.");
        finish(brand, creator, dealId);
        String creatorProfile = creatorProfileId(creator);
        deleteAccount(creator, PASSWORD).andExpect(status().isNoContent());

        record Reads(int deal, int payments, int messages, int user, int profile) {
        }
        List<String> counts = List.of("select count(*) from deals where id = '%s'".formatted(dealId),
                "select count(*) from payments where deal_id = '%s'".formatted(dealId),
                "select count(*) from messages where deal_id = '%s' and kind = 'USER'".formatted(dealId),
                "select count(*) from users where id = '%s'".formatted(creator.id()),
                "select count(*) from creator_profiles where id = '%s'".formatted(creatorProfile));
        java.util.function.BiFunction<String, String, Reads> as = (userId, role) -> {
            if (userId != null) {
                Jwt jwt = Jwt.withTokenValue("test").header("alg", "none").subject(userId).claim("role", role)
                        .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
                SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
            }
            try {
                List<Integer> read = tx.execute(s -> counts.stream().map(sql -> jdbc.queryForObject(sql, Integer.class)).toList());
                return new Reads(read.get(0), read.get(1), read.get(2), read.get(3), read.get(4));
            } finally {
                SecurityContextHolder.clearContext();
            }
        };
        String adminId = one("insert into users (email, role, display_name, review_status) values (?, 'ADMIN', 'Admin', 'APPROVED')"
                + " returning id::text", String.class, "admin-" + java.util.UUID.randomUUID() + "@example.com");

        assertThat(as.apply(brand.id(), "BRAND")).isEqualTo(new Reads(1, 2, 1, 0, 0));
        assertThat(as.apply(adminId, "ADMIN")).isEqualTo(new Reads(1, 2, 0, 1, 1));
        assertThat(as.apply(stranger.id(), "BRAND")).isEqualTo(new Reads(0, 0, 0, 0, 0));
        assertThat(as.apply(null, null)).isEqualTo(new Reads(0, 0, 0, 0, 0));
        // The deleted account's own identity reads nothing new either: its tokens are refused before any query.
        mvc.perform(get("/api/v1/me/deals").header(HttpHeaders.AUTHORIZATION, creator.auth())).andExpect(status().isUnauthorized());
    }
}
