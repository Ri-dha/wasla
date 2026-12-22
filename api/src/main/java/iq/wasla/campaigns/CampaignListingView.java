package iq.wasla.campaigns;

import java.util.List;
import java.util.UUID;

import iq.wasla.profiles.BrandRefView;

/** An open campaign as a creator sees it in the browse list. */
public record CampaignListingView(CampaignView campaign, BrandRefView brand, MyApplicationRef myApplication,
        boolean eligible, Integer closesInDays) {

    public record MyApplicationRef(UUID id, ApplicationState state, UUID dealId) {

        static MyApplicationRef of(Application application) {
            return application == null ? null : new MyApplicationRef(application.getId(), application.getState(), application.getDealId());
        }
    }

    public record CampaignPage(List<CampaignListingView> items, long total, int page, int pageSize, int pageCount) {
    }
}
