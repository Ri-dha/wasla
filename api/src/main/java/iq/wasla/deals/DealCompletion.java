package iq.wasla.deals;

import java.util.List;
import java.util.UUID;

import iq.wasla.campaigns.CampaignCompletion;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.payments.PaymentRepository;
import iq.wasla.payments.PaymentState;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FR-22, FR-09: an active deal completes once every deliverable is approved and every payment is
 * confirmed, in whichever order that happens, and its campaign may complete with it. The system
 * makes the move, whoever's action led to it.
 */
@Component
class DealCompletion {

    private final DealRepository deals;
    private final DeliverableRepository deliverables;
    private final PaymentRepository payments;
    private final DealStateMachine machine;
    private final CampaignCompletion campaigns;
    private final TransactionTemplate tx;

    DealCompletion(DealRepository deals, DeliverableRepository deliverables, PaymentRepository payments,
            DealStateMachine machine, CampaignCompletion campaigns, TransactionTemplate tx) {
        this.deals = deals;
        this.deliverables = deliverables;
        this.payments = payments;
        this.machine = machine;
        this.campaigns = campaigns;
        this.tx = tx;
    }

    /** Call after the approval or confirmation has committed: a transaction still open would stay the user's. */
    void settle(UUID dealId) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Settle a deal after its change has committed");
        }
        RlsContext.asSystem(tx, () -> {
            Deal deal = deals.findByIdForUpdate(dealId).orElse(null);
            if (deal == null || deal.getState() != DealState.ACTIVE || !done(dealId)) {
                return;
            }
            machine.moveAsSystem(deal, DealState.COMPLETED, "completed");
            deals.saveAndFlush(deal);
            campaigns.completeIfEnded(deal.getCampaignId());
        });
    }

    private boolean done(UUID dealId) {
        List<Deliverable> work = deliverables.findByDealIdInOrderByDealIdAscPositionAsc(List.of(dealId));
        var instalments = payments.findByDealIdInOrderByDealIdAscSequenceAsc(List.of(dealId));
        return !work.isEmpty() && work.stream().allMatch(deliverable -> deliverable.getState() == DeliverableState.APPROVED)
                && !instalments.isEmpty()
                && instalments.stream().allMatch(payment -> payment.getState() == PaymentState.CONFIRMED);
    }
}
