package iq.wasla.deals;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import iq.wasla.campaigns.CampaignCompletion;
import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;
import iq.wasla.deals.DealViews.DealDetailView;
import iq.wasla.payments.Payment;
import iq.wasla.payments.PaymentRepository;
import iq.wasla.payments.PaymentState;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * PRD D7, FR-24, FR-03: either side of a running deal raises a dispute, the side that raised it may
 * take it back, and an admin settles it. The moves themselves are made by the database functions
 * of V033, which check the caller again and write the dispute's row, the thread's line and the
 * notices; this checks first so a refusal has its own code.
 */
@Service
class DisputeService {

    static final int MIN_REASON_LENGTH = 20;
    static final int MAX_REASON_LENGTH = 1000;
    static final int MAX_NOTE_LENGTH = 1000;

    record RaiseRequest(String reason) {
    }

    record SettleRequest(@Schema(allowableValues = {"return_to_active", "complete", "cancel"}) String outcome, String note) {
    }

    private final DealRepository deals;
    private final PaymentRepository payments;
    private final DealParties parties;
    private final DealService dealService;
    private final DealCompletion completion;
    private final CampaignCompletion campaignCompletion;
    private final AuditLogService audit;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;

    DisputeService(DealRepository deals, PaymentRepository payments, DealParties parties, DealService dealService,
            DealCompletion completion, CampaignCompletion campaignCompletion, AuditLogService audit, JdbcTemplate jdbc,
            TransactionTemplate tx, Clock clock) {
        this.deals = deals;
        this.payments = payments;
        this.parties = parties;
        this.dealService = dealService;
        this.completion = completion;
        this.campaignCompletion = campaignCompletion;
        this.audit = audit;
        this.jdbc = jdbc;
        this.tx = tx;
        this.clock = clock;
    }

    DealDetailView raise(UUID dealId, RaiseRequest request) {
        UUID userId = CurrentUser.id();
        String reason = request == null || request.reason() == null ? "" : request.reason().strip();
        tx.executeWithoutResult(s -> {
            Deal deal = deals.findByIdForUpdate(dealId).orElseThrow(DealService::notFound);
            requireParty(deal, userId);
            DealState from = deal.getState();
            if (!from.canBeDisputed()) {
                throw invalidState("A dispute is raised on a deal that is active or in review, not one that is " + from.json());
            }
            if (reason.length() < MIN_REASON_LENGTH || reason.length() > MAX_REASON_LENGTH) {
                throw ApiException.invalidField("reason", "Say what the problem is, in " + MIN_REASON_LENGTH + " to "
                        + MAX_REASON_LENGTH + " characters");
            }
            UUID dispute = jdbc.queryForObject("select app.raise_dispute(?, ?, ?)", UUID.class, dealId, reason, now());
            if (dispute == null) {
                throw invalidState("This deal cannot be disputed now");
            }
            audit.record("deal", dealId, "dispute_raised", from.name(), DealState.DISPUTED.name());
        });
        return dealService.get(dealId);
    }

    DealDetailView withdraw(UUID dealId) {
        UUID userId = CurrentUser.id();
        tx.executeWithoutResult(s -> {
            Deal deal = deals.findByIdForUpdate(dealId).orElseThrow(DealService::notFound);
            requireParty(deal, userId);
            if (deal.getState() != DealState.DISPUTED) {
                throw invalidState("A deal that is " + deal.getState().json() + " has no dispute to take back");
            }
            if (!userId.equals(deal.getDisputeRaisedBy())) {
                throw new ApiException(HttpStatus.FORBIDDEN, "not_allowed", "Only the side that raised a dispute takes it back");
            }
            DealState back = deal.getStateBeforeDispute();
            if (!Boolean.TRUE.equals(jdbc.queryForObject("select app.withdraw_dispute(?, ?)", Boolean.class, dealId, now()))) {
                throw invalidState("This deal has no dispute to take back");
            }
            audit.record("deal", dealId, "dispute_withdrawn", DealState.DISPUTED.name(), back.name());
        });
        completion.settle(dealId);
        return dealService.get(dealId);
    }

    /** FR-03: an admin only; the controller's path is closed to everyone else. */
    DealDetailView settle(UUID dealId, SettleRequest request) {
        DisputeOutcome outcome = request == null || request.outcome() == null ? null
                : DisputeOutcome.parseSettlement(request.outcome().strip()).orElse(null);
        if (outcome == null) {
            throw ApiException.invalidField("outcome", "Choose return_to_active, complete or cancel");
        }
        String note = request.note() == null ? "" : request.note().strip();
        if (note.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "note_required", "Write a note both sides will read");
        }
        if (note.length() > MAX_NOTE_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "note_too_long", "The note is longer than 1,000 characters");
        }
        UUID campaignId = tx.execute(s -> {
            // An admin does not lock a deal: the function does, and answers false if it moved meanwhile.
            Deal deal = deals.findById(dealId).orElseThrow(DealService::notFound);
            if (deal.getState() != DealState.DISPUTED) {
                throw invalidState("A deal that is " + deal.getState().json() + " has no dispute to settle");
            }
            DealState to = switch (outcome) {
                case COMPLETE -> DealState.COMPLETED;
                case CANCEL -> DealState.CANCELLED;
                default -> deal.getStateBeforeDispute();
            };
            List<Payment> closing = outcome == DisputeOutcome.RETURN_TO_ACTIVE ? List.of()
                    : payments.findByDealIdInOrderByDealIdAscSequenceAsc(List.of(dealId)).stream()
                            .filter(payment -> payment.getState() != PaymentState.CONFIRMED).toList();
            if (!Boolean.TRUE.equals(jdbc.queryForObject("select app.settle_dispute(?, ?, ?, ?)", Boolean.class, dealId,
                    outcome.name(), note, now()))) {
                throw invalidState("This deal has no dispute to settle");
            }
            audit.record("deal", dealId, "dispute_settled_" + outcome.json(), DealState.DISPUTED.name(),
                    to == null ? null : to.name());
            closing.forEach(payment -> audit.record("payment", payment.getId(), "closed_by_admin",
                    payment.getState().name(), payment.getState().name()));
            return deal.getCampaignId();
        });
        if (outcome == DisputeOutcome.RETURN_TO_ACTIVE) {
            completion.settle(dealId);
        } else {
            campaignCompletion.settle(campaignId);
        }
        return dealService.get(dealId);
    }

    private void requireParty(Deal deal, UUID userId) {
        if (parties.of(deal, userId).isEmpty()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "not_allowed", "Only the deal's brand or creator may do this");
        }
    }

    private Timestamp now() {
        Instant now = clock.instant();
        return Timestamp.from(now);
    }

    private static ApiException invalidState(String message) {
        return new ApiException(HttpStatus.CONFLICT, "invalid_state", message);
    }
}
