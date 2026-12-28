package iq.wasla.campaigns;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

/** The campaign a report is about (THE-39). Runs inside the caller's transaction. */
@Component
public class CampaignReportReads {

    private final CampaignRepository campaigns;

    CampaignReportReads(CampaignRepository campaigns) {
        this.campaigns = campaigns;
    }

    /** The brand's own campaign; someone else's is empty, as if it did not exist (FR-03). */
    public Optional<CampaignView> ownedBy(UUID brandProfileId, UUID campaignId) {
        return campaigns.findById(campaignId).filter(campaign -> campaign.getBrandProfileId().equals(brandProfileId))
                .map(CampaignView::of);
    }

    public static RuntimeException notFound() {
        return CampaignService.notFound();
    }
}
