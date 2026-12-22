package iq.wasla.deals;

import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonValue;

/** Must match the check constraint on deliverables.state. */
public enum DeliverableState {
    TODO,
    SUBMITTED,
    CHANGES_REQUESTED,
    APPROVED;

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }
}
