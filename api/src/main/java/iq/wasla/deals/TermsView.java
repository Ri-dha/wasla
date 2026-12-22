package iq.wasla.deals;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One version of a deal's terms. {@code price} is whole IQD. {@code editedBy} is system for
 * version 1. {@code lockedAt} is set when both sides accepted; {@code changes} is what differs from
 * the version before and is empty for version 1.
 */
public record TermsView(UUID id, UUID dealId, int version, List<TermsDeliverable> deliverables, long price, int revisions,
        UsageRights usageRights, List<TermsPayment> payments, TermsEditor editedBy, UUID editedByUserId, Instant createdAt,
        Instant acceptedByBrandAt, Instant acceptedByCreatorAt, Instant lockedAt, List<TermsChangeView> changes) {

    static TermsView of(ContractTerms terms, ContractTerms previous) {
        TermsContent content = terms.content();
        return new TermsView(terms.getId(), terms.getDealId(), terms.getVersion(), content.deliverables(), content.price(),
                content.revisions(), content.usageRights(), content.payments(), terms.getEditedBy(),
                terms.getEditedByUserId(), terms.getCreatedAt(), terms.getAcceptedByBrandAt(),
                terms.getAcceptedByCreatorAt(), terms.getLockedAt(),
                previous == null ? List.of() : TermsRules.diff(previous.content(), content));
    }
}
