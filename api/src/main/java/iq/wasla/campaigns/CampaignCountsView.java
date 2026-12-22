package iq.wasla.campaigns;

/**
 * {@code applicants} are applied, shortlisted or accepted; {@code newApplicants} are applied or
 * shortlisted and not yet seen by the brand; {@code invited} are invitations waiting for an answer.
 * {@code deals} are the deals accepted applications led to; {@code dealsInProgress} are negotiating,
 * active or in review. Verification is not built (THE-24): that count stays zero.
 */
public record CampaignCountsView(long applicants, long newApplicants, long newVerifiedApplicants, long shortlisted,
        long invited, long rejected, long deals, long dealsInProgress) {

    static final CampaignCountsView NONE_YET = new CampaignCountsView(0, 0, 0, 0, 0, 0, 0, 0);
}
