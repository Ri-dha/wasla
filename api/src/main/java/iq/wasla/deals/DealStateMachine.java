package iq.wasla.deals;

import java.time.Clock;

import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.web.ApiException;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** FR-17, FR-19, PRD D7: the one place a deal changes state; every move writes an audit row. */
@Component
public class DealStateMachine {

    private final AuditLogService audit;
    private final Clock clock;

    DealStateMachine(AuditLogService audit, Clock clock) {
        this.audit = audit;
        this.clock = clock;
    }

    /** Call inside the transaction that loaded the deal. */
    public void move(Deal deal, DealState next, String action) {
        DealState from = deal.getState();
        if (!from.canMoveTo(next)) {
            throw new ApiException(HttpStatus.CONFLICT, "invalid_state",
                    "A deal that is " + from.json() + " cannot become " + next.json());
        }
        deal.enter(next, clock.instant());
        audit.record("deal", deal.getId(), action, from.name(), next.name());
    }
}
