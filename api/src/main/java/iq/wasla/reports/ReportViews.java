package iq.wasla.reports;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import iq.wasla.campaigns.CampaignState;
import iq.wasla.campaigns.CampaignView;
import iq.wasla.profiles.BrandRefView;
import iq.wasla.profiles.CreatorRefView;
import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;
import iq.wasla.stats.SocialAccountViews.FollowerPointView;

/**
 * What the report endpoints answer with. Money is whole IQD. A range is counted in Baghdad days,
 * both ends included; a number "in the range" is counted by the moment its event happened. A deal
 * counts once its terms are signed. A payment an admin closed counts as neither paid nor owed.
 *
 * <p>Numbers of a post (THE-39 RP-08): its views, likes and comments are those of its latest read.
 * Views of a row or a summary are the sum over its approved posts that have numbers, and null when
 * none has. Engagement is likes plus comments over views, in percent to one decimal. Cost per
 * 1,000 views is the confirmed spend shown beside it over those views, in whole IQD. Both are null
 * without views.
 */
public final class ReportViews {

    private ReportViews() {
    }

    /** {@code period}: this_month, last_6_months, this_year or custom. */
    public record ReportRangeView(String period, LocalDate from, LocalDate to) {
    }

    /** {@code month} is {@code YYYY-MM} in Baghdad. */
    public record ReportMonthAmount(String month, long amount) {
    }

    public record ReportMonthCount(String month, long count) {
    }

    /**
     * {@code spend}: payments confirmed in the range. {@code dealsStarted}: terms signed in the
     * range. {@code postsApproved}: deliverables approved in the range. {@code views} and
     * {@code avgEngagement}: of the posts approved in the range, as last read.
     */
    public record BrandReportSummary(long spend, long paymentsConfirmed, long dealsCompleted, long dealsStarted,
            long postsApproved, Long views, Long costPerThousandViews, Double avgEngagement) {
    }

    /**
     * {@code creators} and {@code postsTotal} are as they stand today; the rest is in the range:
     * spend by the day a payment was confirmed, views and engagement by the day a post was approved.
     */
    public record BrandReportCampaignRow(UUID campaignId, String title, CampaignState state, long creators,
            long postsApproved, long postsTotal, long spend, Long views, Double engagement, Long costPerThousandViews) {
    }

    public record BrandReportTotals(long creators, long postsApproved, long postsTotal, long spend, Long views,
            Double engagement, Long costPerThousandViews) {
    }

    /**
     * {@code deals} and {@code revisionsUsed} are as they stand today. {@code delivered}: deliverables
     * submitted in the range; {@code onTime}: those submitted on or before their due date.
     * {@code views} and {@code engagement}: of the creator's posts approved in the range.
     */
    public record BrandReportCreatorRow(CreatorRefView creator, long deals, long paid, long onTime, long delivered,
            long revisionsUsed, Long views, Double engagement, Long costPerThousandViews) {
    }

    /** A row per campaign and per creator the brand has a signed deal with, whatever the range. */
    public record BrandReportView(ReportRangeView range, BrandReportSummary summary, List<ReportMonthAmount> spendByMonth,
            List<BrandReportCampaignRow> byCampaign, BrandReportTotals totals, List<BrandReportCreatorRow> byCreator) {
    }

    /**
     * {@code spend}: confirmed payments; {@code agreed}: the signed prices; {@code posts}: approved
     * deliverables. {@code brandAvgCostPerThousandViews}: the brand's confirmed spend over the
     * views of its posts, across all its campaigns and all time.
     */
    public record CampaignReportSummary(long spend, long agreed, long posts, Long views, Long likesAndComments,
            Double engagement, Long costPerThousandViews, Long brandAvgCostPerThousandViews) {
    }

    /**
     * {@code applications}: applied, shortlisted, accepted or rejected. {@code withConnectedAccount}:
     * of those, the ones whose creator has a connected platform account today. {@code shortlisted}:
     * on the shortlist now. {@code dealsSigned}: deals with signed terms.
     */
    public record CampaignReportFunnel(long applications, long withConnectedAccount, long shortlisted, long dealsSigned,
            long postsApproved) {
    }

    /**
     * A submitted deliverable. {@code postedAt} is when it was last submitted. {@code unavailable}:
     * why an approved post has never been read; null when it has numbers or has not been tried yet.
     */
    public record CampaignReportPostRow(UUID deliverableId, CreatorRefView creator, String title, DeliverableFormat type,
            Platform platform, Instant postedAt, String postUrl, Long views, Long likes, Long comments, Double engagement,
            PostUnavailable unavailable) {
    }

    /** {@code paidOnTime}: payments marked paid on or before their due date, of {@code paymentsTotal}. */
    public record CampaignReportPaymentRow(CreatorRefView creator, long agreed, long confirmed, long paidOnTime,
            long paymentsTotal) {
    }

    /**
     * {@code ranFrom}: the day it was published; {@code ranTo}: the last deliverable's due date, or
     * the campaign's. {@code viewsByDay}: seven numbers, the views gained on each of the 7 days
     * after posting, all posts together. Day 1 is what a post had by its read on the day after it
     * went up, in Baghdad days; a later day is that day's read less the day before's, and a post
     * counts on a day only when it has both reads. {@code metricsReadAt}: the latest read of any post.
     */
    public record CampaignReportView(CampaignView campaign, long creators, LocalDate ranFrom, LocalDate ranTo,
            CampaignReportSummary summary, List<Long> viewsByDay, CampaignReportFunnel funnel,
            List<CampaignReportPostRow> posts, List<CampaignReportPaymentRow> payments, Instant metricsReadAt) {
    }

    /**
     * {@code earned}: payments confirmed in the range. {@code stillOwed}: not yet confirmed, today;
     * {@code overdue}: the part still pending past its date. {@code dealsTotal}: terms signed in the
     * range, with {@code brands} brands. {@code delivered}: deliverables submitted in the range.
     * {@code avgDaysToBePaid}: from the day a payment could first be made (deal start, last approval,
     * or its date) to the day it was marked paid, over payments marked paid in the range; null when
     * there are none. {@code avgDaysLate}: days past the due date, on-time payments counting as 0.
     */
    public record CreatorReportSummary(long earned, long paymentsConfirmed, long stillOwed, long overdue,
            long dealsCompleted, long dealsTotal, long brands, long deliveredOnTime, long delivered,
            Long avgDaysToBePaid, long avgDaysLate) {
    }

    /**
     * {@code deals}, {@code agreed} and {@code stillOwed} are as they stand today. {@code confirmed}:
     * confirmed in the range. {@code paidOnTime} of {@code paymentsPaid}: marked paid in the range.
     */
    public record CreatorReportBrandRow(BrandRefView brand, long deals, long agreed, long confirmed, long stillOwed,
            long paidOnTime, long paymentsPaid) {
    }

    public record CreatorReportTotals(long deals, long agreed, long confirmed, long stillOwed, long paidOnTime,
            long paymentsPaid) {
    }

    /**
     * A deliverable submitted in the range. {@code postedAt} is when it was last submitted.
     * {@code againstAverage}: the post's views against the average views of the creator's connected
     * account on that platform at its latest snapshot, in percent above (+) or below (-); null
     * without either. {@code platformNotConnected}: the creator has no connected account there today.
     */
    public record CreatorReportPostRow(UUID deliverableId, String title, DeliverableFormat type, Platform platform,
            BrandRefView brand, Instant postedAt, Long views, Double engagement, Long againstAverage,
            boolean platformNotConnected, PostUnavailable unavailable) {
    }

    /**
     * A connected account's followers at the last snapshot of each month of the range, oldest
     * first; a month without a snapshot is left out. {@code change}: the last point less the first.
     */
    public record CreatorReportFollowers(Platform platform, List<FollowerPointView> history, long change) {
    }

    /** A row per brand the creator has a signed deal with, whatever the range. {@code followers}: one entry per connected account. */
    public record CreatorReportView(ReportRangeView range, CreatorReportSummary summary,
            List<ReportMonthAmount> earningsByMonth, List<CreatorReportFollowers> followers,
            List<CreatorReportBrandRow> byBrand, CreatorReportTotals totals, List<CreatorReportPostRow> posts) {
    }

    /**
     * {@code signedContracts}: terms signed in the range, against {@code pilotGate}. {@code brands}
     * and {@code creators}: accounts that exist today; {@code verifiedCreators}: of those creators,
     * the ones with a connected account synced in the last 7 days (FR-07). {@code activeBrands}: of those brands, the
     * ones that published a campaign or signed a deal in the range. {@code paymentsTracked}:
     * confirmed in the range. {@code paidLatePercent}: of the payments marked paid in the range,
     * the share marked after the due date.
     */
    public record AdminReportSummary(long signedContracts, int pilotGate, long activeBrands, long brands,
            long verifiedCreators, long creators, long paymentsTracked, long paidLatePercent) {
    }

    /**
     * Accounts on a platform as they stand today. {@code connected}: with a working connection;
     * {@code stale}: of those, last synced more than 7 days ago; {@code syncFailuresToday}:
     * accounts whose last sync failed today, a refused token included.
     */
    public record AdminReportPlatformRow(Platform platform, long connected, long stale, long syncFailuresToday) {
    }

    /** Each step counted by its own date in the range. {@code dealsStarted}: deals opened; {@code termsSigned}: terms signed. */
    public record AdminReportFunnel(long campaignsPublished, long applications, long dealsStarted, long termsSigned,
            long dealsCompleted) {
    }

    /** {@code waiting}: undecided today. {@code approved}, {@code rejected}: decided in the range. */
    public record AdminReportReviewRow(String kind, long waiting, long approved, long rejected) {
    }

    /**
     * By a campaign's first niche: campaigns published, applications sent, deals opened and
     * disputes raised in the range. {@code averageDeal}: the price of those deals, to the nearest
     * 1,000; null when there are none.
     */
    public record AdminReportNicheRow(String nicheId, long campaigns, long applications, long deals, Long averageDeal,
            long disputes) {
    }

    /** {@code medianReviewHours}: from a document's upload to its decision, over those decided in the range. */
    public record AdminReportView(ReportRangeView range, AdminReportSummary summary,
            List<ReportMonthCount> newAccountsByMonth, AdminReportFunnel funnel, List<AdminReportReviewRow> reviews,
            Long medianReviewHours, List<AdminReportPlatformRow> platformConnections, List<AdminReportNicheRow> byNiche) {
    }
}
