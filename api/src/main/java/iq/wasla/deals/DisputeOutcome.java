package iq.wasla.deals;

import java.util.Locale;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonValue;

/** Must match the check constraint on deal_disputes.outcome. The first three are the admin's; the raiser withdraws. */
public enum DisputeOutcome {
    RETURN_TO_ACTIVE,
    COMPLETE,
    CANCEL,
    WITHDRAWN;

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** One of the outcomes an admin may choose. */
    public static Optional<DisputeOutcome> parseSettlement(String json) {
        for (DisputeOutcome value : values()) {
            if (value != WITHDRAWN && value.json().equals(json)) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }
}
