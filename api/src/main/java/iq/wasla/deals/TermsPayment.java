package iq.wasla.deals;

import java.time.LocalDate;

/** One instalment of the price in whole IQD; stored inside contract_terms.payments. */
public record TermsPayment(PaymentTrigger trigger, long amount, LocalDate dueDate) {
}
