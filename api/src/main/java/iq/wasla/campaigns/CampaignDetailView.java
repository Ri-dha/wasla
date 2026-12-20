package iq.wasla.campaigns;

import iq.wasla.profiles.BrandProfileDtos.BrandProfileView;

/**
 * One campaign with its brand. {@code counts} is for the owner and admins; the fields after it are
 * for a viewing creator.
 */
public record CampaignDetailView(CampaignView campaign, BrandProfileView brand, CampaignCountsView counts,
        ApplicationView myApplication, boolean eligible, Integer closesInDays, ApplyAsView applyAs) {

    static CampaignDetailView forOwnerOrAdmin(CampaignView campaign, BrandProfileView brand) {
        return new CampaignDetailView(campaign, brand, CampaignCountsView.NONE_YET, null, false, null, null);
    }
}
