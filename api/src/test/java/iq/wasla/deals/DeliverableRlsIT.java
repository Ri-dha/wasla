package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import iq.wasla.accounts.User;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** NFR-03, FR-03, FR-19, FR-20, FR-21: row-level security on deliverables, their creation when a deal starts (V019) and their moves (V022). */
class DeliverableRlsIT extends DealRlsSupport {

    @Autowired
    DeliverableRepository deliverables;

    @Test
    @DisplayName("FR-19: a deal that starts gets one deliverable per deliverable of its locked terms, and none before")
    void createdWhenTheDealStarts() {
        UUID deal = deal();
        firstTerms(deal);
        signInAs(brand);
        assertThat(deliverables.findByDealIdInOrderByDealIdAscPositionAsc(List.of(deal))).isEmpty();
        update("update contract_terms set accepted_by_brand_at = now() where deal_id = ?", deal);

        signInAs(creator);
        update("update contract_terms set accepted_by_creator_at = now(), locked_at = now() where deal_id = ?", deal);
        update("update deals set state = 'ACTIVE', locked_version = 1, started_at = now() where id = ?", deal);

        assertThat(deliverables.findByDealIdInOrderByDealIdAscPositionAsc(List.of(deal)))
                .extracting(Deliverable::getPosition, Deliverable::getTitle, Deliverable::getType, Deliverable::getPlatform,
                        Deliverable::getDueDate, Deliverable::getState)
                .containsExactly(org.assertj.core.api.Assertions.tuple(1, "1 reel", DeliverableFormat.REEL, Platform.INSTAGRAM,
                        LocalDate.parse("2027-03-30"), DeliverableState.TODO));
    }

    @Test
    @DisplayName("NFR-03, FR-03: the two parties and an admin read a deal's deliverables; a third brand and a third creator read none")
    void onlyThePartiesAndAdminsRead() {
        UUID deal = lockedDeal();

        for (User reader : new User[] {brand, creator, admin}) {
            signInAs(reader);
            assertThat(deliverables.findByDealIdInOrderByDealIdAscPositionAsc(List.of(deal))).hasSize(1);
        }
        for (User stranger : new User[] {otherBrand, otherCreator}) {
            signInAs(stranger);
            assertThat(deliverables.findAll()).isEmpty();
        }
        clearSecurityContext();
        assertThat(deliverables.findAll()).isEmpty();
    }

    @Test
    @DisplayName("NFR-03: nobody but system code adds or deletes a deliverable; a stranger and an admin change none")
    void nobodyAddsOrDeletes() {
        UUID deal = lockedDeal();

        for (User user : new User[] {brand, creator, admin, otherBrand}) {
            signInAs(user);
            assertThatThrownBy(() -> update(
                    "insert into deliverables (deal_id, position, title, type, platform, due_date) values (?, 2, 'Extra', 'REEL', 'INSTAGRAM', '2027-04-01')",
                    deal)).rootCause().hasMessageContaining("row-level security");
            assertThatThrownBy(() -> update("delete from deliverables where deal_id = ?", deal))
                    .rootCause().hasMessageContaining("permission denied");
        }
        for (User outsider : new User[] {admin, otherBrand, otherCreator}) {
            signInAs(outsider);
            assertThat(update(SUBMIT, deal)).isZero();
        }
    }

    @Test
    @DisplayName("FR-20, NFR-03: only the deal's creator submits, again while it waits and after changes were asked, and sets nothing but the submission")
    void creatorSubmits() {
        UUID deal = lockedDeal();

        signInAs(brand);
        assertThatThrownBy(() -> update(SUBMIT, deal)).rootCause().hasMessageContaining("a brand cannot move a deliverable from TODO to SUBMITTED");

        signInAs(creator);
        assertThatThrownBy(() -> update("update deliverables set state = 'APPROVED', approved_at = now() where deal_id = ?", deal))
                .rootCause().hasMessageContaining("a creator cannot move a deliverable from TODO to APPROVED");
        assertThatThrownBy(() -> update("update deliverables set due_date = '2028-01-01' where deal_id = ?", deal))
                .rootCause().hasMessageContaining("what a deliverable asks for cannot change");
        assertThatThrownBy(() -> update(SUBMIT.replace("submitted_at = now()", "submitted_at = now(), change_note = 'mine'"), deal))
                .rootCause().hasMessageContaining("submitting sets the post link");
        assertThatThrownBy(() -> update("update deliverables set state = 'SUBMITTED', submitted_at = now() where deal_id = ?", deal))
                .rootCause().hasMessageContaining("deliverables_submission_complete");
        assertThat(update(SUBMIT, deal)).isOne();
        assertThat(update(SUBMIT, deal)).isOne();
        assertThatThrownBy(() -> update("update deliverables set state = 'TODO' where deal_id = ?", deal))
                .rootCause().hasMessageContaining("a creator cannot move a deliverable from SUBMITTED to TODO");

        asSystem("update deals set state = 'IN_REVIEW' where id = ?", deal);
        signInAs(brand);
        assertThat(update("update deliverables set state = 'CHANGES_REQUESTED', change_note = 'Brighter' where deal_id = ?", deal)).isOne();
        signInAs(creator);
        assertThat(update(SUBMIT, deal)).isOne();
        assertThat(one("select change_note from deliverables where deal_id = ?", deal)).isEqualTo("Brighter");
    }

    @Test
    @DisplayName("FR-21, NFR-03: only the deal's brand approves or asks for changes with a note, only what is submitted, and an approved deliverable never changes")
    void brandReviews() {
        UUID deal = lockedDeal();
        String approve = "update deliverables set state = 'APPROVED', approved_at = now() where deal_id = ?";

        signInAs(brand);
        assertThatThrownBy(() -> update(approve, deal)).rootCause().hasMessageContaining("a brand cannot move a deliverable from TODO to APPROVED");
        signInAs(creator);
        update(SUBMIT, deal);
        assertThatThrownBy(() -> update(approve, deal)).rootCause().hasMessageContaining("a creator cannot move a deliverable from SUBMITTED to APPROVED");

        signInAs(brand);
        assertThatThrownBy(() -> update("update deliverables set state = 'CHANGES_REQUESTED' where deal_id = ?", deal))
                .rootCause().hasMessageContaining("asking for changes sets the note");
        assertThatThrownBy(() -> update("update deliverables set state = 'APPROVED', approved_at = now(), post_url = 'https://instagram.com/x' where deal_id = ?", deal))
                .rootCause().hasMessageContaining("approving sets the time");
        assertThatThrownBy(() -> update("update deliverables set state = 'APPROVED' where deal_id = ?", deal))
                .rootCause().hasMessageContaining("deliverables_approved_at_set");
        assertThat(update(approve, deal)).isOne();

        for (User party : new User[] {brand, creator}) {
            signInAs(party);
            assertThatThrownBy(() -> update(SUBMIT, deal)).rootCause().hasMessageContaining("an approved deliverable never changes");
            assertThatThrownBy(() -> update("update deliverables set state = 'CHANGES_REQUESTED', change_note = 'Again' where deal_id = ?", deal))
                    .rootCause().hasMessageContaining("an approved deliverable never changes");
        }
    }

    @Test
    @DisplayName("FR-20: a deliverable moves only while its deal is active or in review")
    void onlyWhileTheDealRuns() {
        UUID deal = lockedDeal();
        asSystem("update deals set state = 'DISPUTED' where id = ?", deal);

        signInAs(creator);
        assertThatThrownBy(() -> update(SUBMIT, deal)).rootCause().hasMessageContaining("only while its deal is active or in review");
    }

    @Test
    @DisplayName("FR-20, FR-21: a party moves a running deal only between active and in review, following its deliverables; only the brand uses a revision, one at a time, up to the agreed count")
    void dealFollowsItsDeliverables() {
        UUID deal = lockedDeal();
        String inReview = "update deals set state = 'IN_REVIEW' where id = ?";
        String useRevision = "update deals set revisions_used = revisions_used + 1 where id = ?";

        signInAs(creator);
        assertThatThrownBy(() -> update(inReview, deal)).rootCause().hasMessageContaining("in review exactly while a deliverable waits");
        update(SUBMIT, deal);
        assertThatThrownBy(() -> update("update deals set state = 'IN_REVIEW', completed_at = now() where id = ?", deal))
                .rootCause().hasMessageContaining("a running deal changes only between active and in review");
        signInAs(brand);
        assertThatThrownBy(() -> update(useRevision, deal)).rootCause().hasMessageContaining("only the brand uses a revision");
        signInAs(creator);
        assertThat(update(inReview, deal)).isOne();
        assertThatThrownBy(() -> update("update deals set state = 'ACTIVE' where id = ?", deal))
                .rootCause().hasMessageContaining("in review exactly while a deliverable waits");
        assertThatThrownBy(() -> update(useRevision, deal)).rootCause().hasMessageContaining("only the brand uses a revision");

        signInAs(brand);
        assertThatThrownBy(() -> update("update deals set revisions_used = 2 where id = ?", deal))
                .rootCause().hasMessageContaining("only the brand uses a revision");
        update("update deliverables set state = 'CHANGES_REQUESTED', change_note = 'Brighter' where deal_id = ?", deal);
        assertThat(update("update deals set state = 'ACTIVE', revisions_used = 1 where id = ?", deal)).isOne();

        signInAs(creator);
        update(SUBMIT, deal);
        update(inReview, deal);
        signInAs(brand);
        assertThatThrownBy(() -> update(useRevision, deal)).rootCause().hasMessageContaining("the agreed revisions are used up");
        signInAs(admin);
        assertThat(update("update deals set state = 'ACTIVE' where id = ?", deal)).isZero();
    }

    @Test
    @DisplayName("FR-03, NFR-03: a screenshot is a file its creator uploaded for that; the deal's brand and admins read it while the deliverable holds it, nobody else does")
    void screenshotIsReadByThePartiesOnly() {
        UUID deal = lockedDeal();
        UUID screenshot = file(creator, "DELIVERABLE_SCREENSHOT");
        UUID avatar = file(creator, "AVATAR");
        UUID foreign = file(otherCreator, "DELIVERABLE_SCREENSHOT");
        String attach = SUBMIT.replace("submitted_at = now()", "submitted_at = now(), screenshot_file_id = ?");

        signInAs(brand);
        assertThat(readsFile(screenshot)).isFalse();
        signInAs(creator);
        for (UUID refused : new UUID[] {avatar, foreign}) {
            assertThatThrownBy(() -> update(attach, refused, deal)).rootCause().hasMessageContaining("a screenshot is a file its creator uploaded");
        }
        assertThat(update(attach, screenshot, deal)).isOne();

        for (User reader : new User[] {brand, creator, admin}) {
            signInAs(reader);
            assertThat(readsFile(screenshot)).isTrue();
        }
        for (User stranger : new User[] {otherBrand, otherCreator}) {
            signInAs(stranger);
            assertThat(readsFile(screenshot)).isFalse();
        }
        clearSecurityContext();
        assertThat(readsFile(screenshot)).isFalse();

        signInAs(creator);
        update(SUBMIT.replace("submitted_at = now()", "submitted_at = now(), screenshot_file_id = null"), deal);
        signInAs(brand);
        assertThat(readsFile(screenshot)).isFalse();
        assertThat(readsFile(avatar)).isFalse();
    }

    @AfterEach
    void deleteFiles() {
        asSystem("delete from files where owner_id in (?, ?)", creator.getId(), otherCreator.getId());
    }

    private static final String SUBMIT = "update deliverables set state = 'SUBMITTED', post_url = 'https://www.instagram.com/reel/abc', submitted_at = now() where deal_id = ?";

    private UUID file(User owner, String purpose) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("""
                insert into files (owner_id, purpose, object_key, original_name, content_type, size_bytes)
                values (?, ?, ?, 'shot.png', 'image/png', 10) returning id
                """, UUID.class, owner.getId(), purpose, "test/" + UUID.randomUUID()));
    }

    private boolean readsFile(UUID fileId) {
        return count("select count(*) from files where id = ?", fileId) == 1;
    }

    private String one(String sql, Object... args) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(sql, String.class, args));
    }
}
