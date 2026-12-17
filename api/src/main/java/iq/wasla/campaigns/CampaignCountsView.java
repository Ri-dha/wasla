package iq.wasla.campaigns;

/** Applications and deals arrive with THE-16 and THE-18; until then every count is zero. */
public record CampaignCountsView(long applicants, long newApplicants, long newVerifiedApplicants, long shortlisted,
        long invited, long rejected, long deals, long dealsInProgress) {

    static final CampaignCountsView NONE_YET = new CampaignCountsView(0, 0, 0, 0, 0, 0, 0, 0);
}
