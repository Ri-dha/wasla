package iq.wasla.deals;

import java.math.BigDecimal;
import java.util.List;

/**
 * PRD D2: the whole draft a party proposes. Money is whole IQD; dates are yyyy-MM-dd; {@code type},
 * {@code platform}, {@code usageRights} and {@code trigger} are the lower-case names the views use.
 */
public record TermsRequest(List<DeliverableInput> deliverables, BigDecimal price, Integer revisions, String usageRights,
        List<PaymentInput> payments) {

    public record DeliverableInput(String title, String type, String platform, String dueDate) {
    }

    public record PaymentInput(String trigger, BigDecimal amount, String dueDate) {
    }
}
