package iq.wasla.campaigns;

/**
 * {@code applicants} are applied, shortlisted or accepted; {@code newApplicants} are applied or
 * shortlisted and not yet seen by the brand; {@code invited} are invitations waiting for an answer.
 * Verification and deals are not built (THE-24, THE-18): those counts stay zero.
 */
public record CampaignCountsView(long applicants, long newApplicants, long newVerifiedApplicants, long shortlisted,
        long invited, long rejected, long deals, long dealsInProgress) {

    static final CampaignCountsView NONE_YET = new CampaignCountsView(0, 0, 0, 0, 0, 0, 0, 0);
}
