package iq.wasla.campaigns;

import java.time.Clock;

import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.web.ApiException;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** FR-09: the one place a campaign changes state; every move writes an audit row. */
@Component
public class CampaignStateMachine {

    private final AuditLogService audit;
    private final Clock clock;

    CampaignStateMachine(AuditLogService audit, Clock clock) {
        this.audit = audit;
        this.clock = clock;
    }

    /** Call inside the transaction that loaded the campaign. */
    public void move(Campaign campaign, CampaignState next, String action) {
        CampaignState from = campaign.getState();
        if (!from.canMoveTo(next)) {
            throw new ApiException(HttpStatus.CONFLICT, "invalid_state",
                    "A campaign that is " + from.json() + " cannot become " + next.json());
        }
        campaign.enter(next, clock.instant());
        audit.record("campaign", campaign.getId(), action, from.name(), next.name());
    }
}
