package iq.wasla.deals;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.files.FileView;
import iq.wasla.payments.Payment;
import iq.wasla.payments.PaymentState;
import iq.wasla.payments.PaymentTrigger;
import iq.wasla.profiles.BrandRefView;
import iq.wasla.profiles.CreatorRefView;
import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;

/** What the deal endpoints answer with. Money is whole IQD. */
public final class DealViews {

    private DealViews() {
    }

    /**
     * {@code brandId} and {@code creatorId} are profile ids. {@code totalPrice} is the price of the
     * current terms. {@code revisionsUsed} counts the brand's change requests.
     */
    public record DealView(UUID id, UUID campaignId, UUID brandId, UUID creatorId, UUID applicationId, DealState state,
            int currentVersion, Integer lockedVersion, long totalPrice, int revisionsUsed, Instant createdAt,
            Instant startedAt, Instant completedAt, Instant cancelledAt) {

        static DealView of(Deal deal, long totalPrice) {
            return new DealView(deal.getId(), deal.getCampaignId(), deal.getBrandProfileId(), deal.getCreatorProfileId(),
                    deal.getApplicationId(), deal.getState(), deal.getCurrentVersion(), deal.getLockedVersion(), totalPrice,
                    deal.getRevisionsUsed(), deal.getCreatedAt(), deal.getStartedAt(), deal.getCompletedAt(), deal.getCancelledAt());
        }
    }

    public record CampaignRef(UUID id, String title) {
    }

    /** What the viewer may do on one deliverable right now; all false for an admin. */
    public record DeliverablePermissions(boolean submit, boolean approve, boolean requestChanges) {
    }

    /**
     * {@code screenshot} is read at its {@code url} with the access token. {@code changeNote} is the
     * brand's last request. {@code daysLate} is never stored: whole days past the due date in
     * Asia/Baghdad, to today while the creator still has to submit and to the day it was submitted
     * after that; 0 when on time.
     */
    public record DeliverableView(UUID id, UUID dealId, String title, DeliverableFormat type, Platform platform,
            LocalDate dueDate, DeliverableState state, String postUrl, FileView screenshot, Instant submittedAt,
            Instant approvedAt, String changeNote, long daysLate, DeliverablePermissions can) {

        /** {@code viewer} is null for an admin. */
        static DeliverableView of(Deliverable deliverable, Deal deal, Party viewer, int revisionsLeft, LocalDate today,
                FileView screenshot) {
            boolean live = deal.getState() == DealState.ACTIVE || deal.getState() == DealState.IN_REVIEW;
            boolean review = live && viewer == Party.BRAND && deliverable.getState() == DeliverableState.SUBMITTED;
            return new DeliverableView(deliverable.getId(), deliverable.getDealId(), deliverable.getTitle(),
                    deliverable.getType(), deliverable.getPlatform(), deliverable.getDueDate(), deliverable.getState(),
                    deliverable.getPostUrl(), screenshot, deliverable.getSubmittedAt(), deliverable.getApprovedAt(),
                    deliverable.getChangeNote(), deliverable.daysLate(today, CampaignRules.BAGHDAD),
                    new DeliverablePermissions(
                            live && viewer == Party.CREATOR && deliverable.getState() != DeliverableState.APPROVED,
                            review, review && revisionsLeft > 0));
        }
    }

    /** What the viewer may do on one payment right now; all false for an admin. */
    public record PaymentPermissions(boolean markPaid, boolean unmark, boolean confirm, boolean reportNotReceived) {
    }

    /**
     * {@code state} is pending, marked_paid, confirmed or overdue; overdue is a pending payment past
     * its due date in Asia/Baghdad. {@code receipt} is read at its {@code url} with the access token.
     * {@code notReceivedNote} is what the creator wrote when reporting the last marking as not
     * received; it goes when the payment is marked paid again. {@code autoConfirmsOn} is the day a
     * marked payment is confirmed by the system if the creator does nothing.
     */
    public record PaymentView(UUID id, UUID dealId, int sequence, long amount, String currency, LocalDate dueDate,
            String state, PaymentTrigger trigger, String reference, FileView receipt, Instant markedPaidAt,
            Instant confirmedAt, String notReceivedNote, LocalDate autoConfirmsOn, PaymentPermissions can) {

        /** {@code viewer} is null for an admin. */
        static PaymentView of(Payment payment, Deal deal, Party viewer, LocalDate today, int autoConfirmDays, FileView receipt) {
            boolean live = deal.getState() == DealState.ACTIVE || deal.getState() == DealState.IN_REVIEW;
            boolean marked = live && payment.getState() == PaymentState.MARKED_PAID;
            return new PaymentView(payment.getId(), payment.getDealId(), payment.getSequence(), payment.getAmount(),
                    payment.getCurrency(), payment.getDueDate(),
                    payment.isOverdue(today) ? "overdue" : payment.getState().json(), payment.getTrigger(),
                    payment.getReference(), receipt, payment.getMarkedPaidAt(), payment.getConfirmedAt(),
                    payment.getNotReceivedNote(),
                    live ? payment.autoConfirmsOn(autoConfirmDays, CampaignRules.BAGHDAD) : null,
                    new PaymentPermissions(live && viewer == Party.BRAND && payment.getState() == PaymentState.PENDING,
                            marked && viewer == Party.BRAND, marked && viewer == Party.CREATOR,
                            marked && viewer == Party.CREATOR));
        }
    }

    /**
     * {@code agreed} is the deal's price. {@code owed} is not yet marked paid, {@code overdue} the
     * part of it past its date, {@code outstanding} everything the creator has not confirmed.
     */
    public record PaymentTotalsView(long agreed, long owed, int owedCount, long markedPaid, int markedPaidCount,
            long confirmed, int confirmedCount, long overdue, int overdueCount, long overdueMaxDays, long outstanding,
            int outstandingCount) {
    }

    /**
     * A deal as a list row. {@code nextStep} is what the viewer (for an admin, the brand) should do:
     * review_terms, waiting_for_other_side, review_deliverable, submit_deliverable,
     * waiting_for_creator, payment_overdue, mark_payment, confirm_payment, waiting_for_payment,
     * paid_and_confirmed, with_admin or cancelled. {@code unreadMessages} counts what the viewer has
     * not read of the deal's thread, leaving out the opening line and what they or their side did; 0 for an admin.
     */
    public record DealSummaryView(DealView deal, CampaignRef campaign, BrandRefView brand, CreatorRefView creator,
            int deliverablesApproved, int deliverablesTotal, NextStep nextStep, int unreadMessages) {
    }

    public record DealTabCounts(long all, long negotiating, long active, long inReview, long completed,
            long cancelledOrDisputed) {
    }

    /** Newest first. The counts cover every deal the viewer reads, whatever the tab. */
    public record DealListView(List<DealSummaryView> rows, DealTabCounts counts) {
    }

    public record DealRef(UUID id, DealState state) {
    }

    /** A payment as a row of the payments list. {@code of} is how many payments its deal has. */
    public record PaymentRowView(PaymentView payment, int of, DealRef deal, CampaignRef campaign, BrandRefView brand,
            CreatorRefView creator, long daysOverdue) {
    }

    /** The totals cover every payment the viewer reads on deals that were not cancelled, whatever the state asked for. */
    public record PaymentListView(List<PaymentRowView> rows, PaymentTotalsView totals) {
    }

    /** What the viewer may do right now; all false for an admin. */
    public record DealPermissions(boolean editTerms, boolean acceptTerms, boolean cancel, boolean sendMessage) {
    }

    /**
     * The whole deal. {@code viewerParty} is null for an admin. {@code terms} is the newest version.
     * {@code deliverables} and {@code payments} are empty until the terms lock.
     */
    public record DealDetailView(DealView deal, CampaignRef campaign, BrandRefView brand, CreatorRefView creator,
            int deliverablesApproved, int deliverablesTotal, NextStep nextStep, int unreadMessages, Party viewerParty,
            TermsView terms,
            List<DeliverableView> deliverables, List<PaymentView> payments, PaymentTotalsView totals, int revisionsLeft,
            DealPermissions can) {
    }
}
