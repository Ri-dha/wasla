package iq.wasla.deals;

import java.util.List;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** What both sides agree on in one terms version. Price is whole IQD. */
record TermsContent(List<TermsDeliverable> deliverables, long price, int revisions, UsageRights usageRights,
        List<TermsPayment> payments) {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<List<TermsDeliverable>> DELIVERABLES = new TypeReference<>() {
    };
    private static final TypeReference<List<TermsPayment>> PAYMENTS = new TypeReference<>() {
    };

    TermsContent {
        deliverables = List.copyOf(deliverables);
        payments = List.copyOf(payments);
    }

    String deliverablesJson() {
        return JSON.writeValueAsString(deliverables);
    }

    String paymentsJson() {
        return JSON.writeValueAsString(payments);
    }

    static TermsContent of(String deliverablesJson, long price, int revisions, UsageRights usageRights,
            String paymentsJson) {
        return new TermsContent(JSON.readValue(deliverablesJson, DELIVERABLES), price, revisions, usageRights,
                JSON.readValue(paymentsJson, PAYMENTS));
    }
}
