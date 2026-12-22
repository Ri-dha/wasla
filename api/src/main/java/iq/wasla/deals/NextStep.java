package iq.wasla.deals;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonValue;

import iq.wasla.payments.Payment;
import iq.wasla.payments.PaymentState;

/** PRD D1: the one thing a deal is waiting for, as the list shows it to each side. */
public enum NextStep {
    REVIEW_TERMS,
    WAITING_FOR_OTHER_SIDE,
    REVIEW_DELIVERABLE,
    SUBMIT_DELIVERABLE,
    WAITING_FOR_CREATOR,
    PAYMENT_OVERDUE,
    MARK_PAYMENT,
    CONFIRM_PAYMENT,
    WAITING_FOR_PAYMENT,
    PAID_AND_CONFIRMED,
    WITH_ADMIN,
    CANCELLED;

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }

    static NextStep of(Deal deal, ContractTerms current, List<Deliverable> deliverables, List<Payment> payments,
            Party viewer, LocalDate today) {
        switch (deal.getState()) {
            case CANCELLED:
                return CANCELLED;
            case DISPUTED:
                return WITH_ADMIN;
            case COMPLETED:
                return PAID_AND_CONFIRMED;
            case NEGOTIATING:
                return current.acceptedBy(viewer) ? WAITING_FOR_OTHER_SIDE : REVIEW_TERMS;
            default:
                break;
        }
        boolean toSubmit = deliverables.stream().anyMatch(deliverable -> deliverable.getState() == DeliverableState.TODO
                || deliverable.getState() == DeliverableState.CHANGES_REQUESTED);
        boolean submitted = deliverables.stream().anyMatch(deliverable -> deliverable.getState() == DeliverableState.SUBMITTED);
        if (viewer == Party.BRAND) {
            if (submitted) {
                return REVIEW_DELIVERABLE;
            }
            if (payments.stream().anyMatch(payment -> payment.isOverdue(today))) {
                return PAYMENT_OVERDUE;
            }
            if (toSubmit) {
                return WAITING_FOR_CREATOR;
            }
            return payments.stream().anyMatch(payment -> payment.getState() == PaymentState.PENDING) ? MARK_PAYMENT
                    : WAITING_FOR_CREATOR;
        }
        if (payments.stream().anyMatch(payment -> payment.getState() == PaymentState.MARKED_PAID)) {
            return CONFIRM_PAYMENT;
        }
        if (toSubmit) {
            return SUBMIT_DELIVERABLE;
        }
        return submitted ? WAITING_FOR_OTHER_SIDE : WAITING_FOR_PAYMENT;
    }
}
