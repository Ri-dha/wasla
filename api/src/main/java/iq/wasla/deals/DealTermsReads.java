package iq.wasla.deals;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

/** What other modules may read of a deal's terms. */
@Component
public class DealTermsReads {

    private final ContractTermsRepository terms;

    DealTermsReads(ContractTermsRepository terms) {
        this.terms = terms;
    }

    /**
     * What the newest terms of each deal changed from the version before; a deal still on version 1
     * is left out. Call inside a transaction, as someone who reads the deals.
     */
    public Map<UUID, List<TermsChangeView>> newestChanges(Collection<UUID> dealIds) {
        if (dealIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, ContractTerms> before = terms.findBeforeCurrentOf(dealIds).stream()
                .collect(Collectors.toMap(ContractTerms::getDealId, Function.identity()));
        return terms.findCurrentOf(dealIds).stream().filter(current -> before.containsKey(current.getDealId()))
                .collect(Collectors.toMap(ContractTerms::getDealId,
                        current -> TermsRules.diff(before.get(current.getDealId()).content(), current.content())));
    }
}
