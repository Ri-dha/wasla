package iq.wasla.campaigns;

import java.util.List;

/** The brand's campaigns, newest first, with a count per state for the tabs whatever the filter. */
public record BrandCampaignListView(List<BrandCampaignRowView> rows, CampaignStateCountsView countsByState) {

    public record BrandCampaignRowView(CampaignView campaign, CampaignCountsView counts) {
    }

    public record CampaignStateCountsView(long draft, long open, long closed, long completed, long all) {
    }
}
