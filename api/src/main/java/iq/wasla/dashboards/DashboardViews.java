package iq.wasla.dashboards;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import iq.wasla.campaigns.BrandCampaignListView.BrandCampaignRowView;
import iq.wasla.campaigns.CampaignListingView;
import iq.wasla.deals.TermsChangeView;
import iq.wasla.files.FileView;
import iq.wasla.profiles.BrandProfileDtos.BrandProfileView;
import iq.wasla.profiles.CreatorProfileView;
import iq.wasla.stats.SocialAccountViews.SocialAccountView;

/** What the dashboard endpoints answer with. Money is whole IQD. */
public final class DashboardViews {

    private DashboardViews() {
    }

    /**
     * One row of "needs your attention". {@code kind} for a brand: review_deliverable,
     * payment_overdue, terms_changed, new_applicants; for a creator: confirm_payment,
     * deliverable_due, changes_requested, terms_changed, invitation. {@code actorName} is the other
     * side. {@code days} is days late for payment_overdue and days left otherwise (negative when
     * past). Fields a kind does not use are null.
     */
    public record AttentionView(String id, String kind, String actorName, FileView actorImage, UUID campaignId,
            String campaignTitle, UUID dealId, UUID paymentId, UUID deliverableId, UUID applicationId,
            String deliverableTitle, Long amount, LocalDate dueDate, Long days, Long count, Long verifiedCount,
            Integer revisionsLeft, Long budgetMin, Long budgetMax, List<TermsChangeView> changes) {
    }

    /**
     * {@code campaignsClosingThisWeek}: open, with the deadline within 7 days. {@code newApplicants}:
     * applied or shortlisted and not yet seen. {@code activeDeals}: active or in review.
     * {@code owed}: not yet marked paid, on deals that were not cancelled; {@code overdue}: the part
     * of it past its date.
     */
    public record BrandStats(long openCampaigns, long campaignsClosingThisWeek, long newApplicants, long activeDeals,
            long dealsWaitingForReview, long owed, long overdue) {
    }

    /** {@code attention}: at most 10, the most urgent first. {@code campaigns}: the newest three that are not drafts. */
    public record BrandDashboardView(BrandProfileView brand, BrandStats stats, List<AttentionView> attention,
            List<BrandCampaignRowView> campaigns) {
    }

    /**
     * {@code applicationsWaiting}: applied or shortlisted. {@code invitations}: waiting for an answer
     * on a campaign that is still open; {@code invitationFrom} is the brand of the newest.
     * {@code deliverablesDueThisWeek}: still to submit and due within 7 days or already late.
     * {@code owedToYou}: everything not yet confirmed; {@code markedPaidToConfirm}: the part marked paid.
     */
    public record CreatorStats(long applicationsWaiting, long shortlisted, long invitations, String invitationFrom,
            long activeDeals, long deliverablesDueThisWeek, long owedToYou, long markedPaidToConfirm) {
    }

    /** {@code staleAccounts}: the creator's connected accounts last synced more than 7 days ago. */
    public record CreatorDashboardView(CreatorProfileView profile, List<SocialAccountView> staleAccounts, CreatorStats stats,
            List<AttentionView> attention, List<CampaignListingView> suggestedCampaigns) {
    }
}
