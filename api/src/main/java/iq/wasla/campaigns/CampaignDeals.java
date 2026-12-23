package iq.wasla.campaigns;

import java.util.UUID;

/**
 * FR-09: what a campaign needs to know about its deals to complete. The deals module implements
 * it, so campaigns need not know about deals.
 */
public interface CampaignDeals {

    /** True when the campaign has at least one deal and every one of them is completed or cancelled. */
    boolean allEnded(UUID campaignId);
}
