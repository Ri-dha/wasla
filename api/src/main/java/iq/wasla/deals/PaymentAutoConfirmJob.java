package iq.wasla.deals;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.payments.Payment;
import iq.wasla.payments.PaymentRepository;
import iq.wasla.payments.PaymentState;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FR-26, FR-22: a payment the brand marked paid and the creator neither confirmed nor reported is
 * confirmed by the system, so a deal does not wait for ever. A payment marked on day D in Baghdad
 * is confirmed on day D + {@code wasla.payments.auto-confirm-days}.
 */
@Component
public class PaymentAutoConfirmJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentAutoConfirmJob.class);

    private final PaymentRepository payments;
    private final DealRepository deals;
    private final DealCompletion completion;
    private final AuditLogService audit;
    private final int days;
    private final TransactionTemplate tx;
    private final Clock clock;

    PaymentAutoConfirmJob(PaymentRepository payments, DealRepository deals, DealCompletion completion, AuditLogService audit,
            @Value("${wasla.payments.auto-confirm-days}") int days, TransactionTemplate tx, Clock clock) {
        this.payments = payments;
        this.deals = deals;
        this.completion = completion;
        this.audit = audit;
        this.days = days;
        this.tx = tx;
        this.clock = clock;
    }

    @Scheduled(cron = "${wasla.jobs.payment-auto-confirm.cron:0 20 0 * * *}", zone = "Asia/Baghdad")
    @SchedulerLock(name = "payment-auto-confirm", lockAtMostFor = "PT10M", lockAtLeastFor = "PT1M")
    public void run() {
        int confirmed = confirmOverdue(clock);
        log.info("Confirmed {} payment(s) left at marked paid for {} days", confirmed, days);
    }

    /**
     * Confirms every payment whose day has come by {@code clock}, each in its own transaction, then
     * completes any deal left with nothing to do, including one an earlier failure left behind; no lock.
     */
    public int confirmOverdue(Clock clock) {
        LocalDate today = CampaignRules.today(clock);
        Instant before = today.minusDays(days - 1L).atStartOfDay(CampaignRules.BAGHDAD).toInstant();
        int confirmed = 0;
        for (UUID paymentId : RlsContext.asSystem(tx, () -> payments.findMarkedPaidBefore(before))) {
            if (RlsContext.asSystem(tx, () -> confirm(paymentId, before, clock.instant()))) {
                confirmed++;
            }
        }
        RlsContext.asSystem(tx, deals::findReadyToComplete).forEach(completion::settle);
        return confirmed;
    }

    /** A disputed or cancelled deal is frozen: its payments wait, and after a dispute the days count again from the return to work. */
    private boolean confirm(UUID paymentId, Instant before, Instant now) {
        Deal deal = deals.findByIdForUpdate(payments.findDealIdById(paymentId).orElseThrow()).orElseThrow();
        Payment payment = payments.findById(paymentId).orElseThrow();
        if (payment.getState() != PaymentState.MARKED_PAID
                || (deal.getState() != DealState.ACTIVE && deal.getState() != DealState.IN_REVIEW)
                || !payment.confirmClockStart(deal.getWorkResumedAt()).isBefore(before)) {
            return false;
        }
        payment.confirm(now);
        payments.saveAndFlush(payment);
        audit.recordAsSystem("payment", payment.getId(), "auto_confirmed", PaymentState.MARKED_PAID.name(),
                PaymentState.CONFIRMED.name());
        return true;
    }
}
