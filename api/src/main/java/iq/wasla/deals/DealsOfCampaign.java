package iq.wasla.deals;

import java.util.List;
import java.util.UUID;

import iq.wasla.campaigns.CampaignDeals;

import org.springframework.stereotype.Component;

/** FR-09: a campaign's deals have all ended when it has one and each is completed or cancelled. */
@Component
class DealsOfCampaign implements CampaignDeals {

    private final DealRepository deals;

    DealsOfCampaign(DealRepository deals) {
        this.deals = deals;
    }

    @Override
    public boolean allEnded(UUID campaignId) {
        return deals.countByCampaignId(campaignId) > 0
                && deals.countByCampaignIdAndStateNotIn(campaignId, List.of(DealState.COMPLETED, DealState.CANCELLED)) == 0;
    }
}
