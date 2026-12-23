package iq.wasla.campaigns;

import java.util.UUID;

import iq.wasla.common.rls.RlsContext;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FR-09: a closed campaign completes once it has a deal and all its deals are completed or
 * cancelled. The system makes the move, whoever's action led to it.
 */
@Component
public class CampaignCompletion {

    private final CampaignRepository campaigns;
    private final CampaignStateMachine states;
    private final CampaignDeals deals;
    private final TransactionTemplate tx;

    CampaignCompletion(CampaignRepository campaigns, CampaignStateMachine states, CampaignDeals deals, TransactionTemplate tx) {
        this.campaigns = campaigns;
        this.states = states;
        this.deals = deals;
        this.tx = tx;
    }

    /** Call after the change that may have ended the campaign has committed: a transaction still open would stay the user's. */
    public void settle(UUID campaignId) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Settle a campaign after its change has committed");
        }
        RlsContext.asSystem(tx, () -> {
            completeIfEnded(campaignId);
        });
    }

    /** Call inside a system transaction. */
    public void completeIfEnded(UUID campaignId) {
        Campaign campaign = campaigns.findByIdForUpdate(campaignId).orElse(null);
        if (campaign == null || campaign.getState() != CampaignState.CLOSED || !deals.allEnded(campaignId)) {
            return;
        }
        states.moveAsSystem(campaign, CampaignState.COMPLETED, "completed");
        campaigns.saveAndFlush(campaign);
    }
}
