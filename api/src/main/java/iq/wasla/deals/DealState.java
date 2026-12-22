package iq.wasla.deals;

import java.util.Locale;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonValue;

/** Must match the check constraint on deals.state. */
public enum DealState {
    NEGOTIATING,
    ACTIVE,
    IN_REVIEW,
    COMPLETED,
    CANCELLED,
    DISPUTED;

    /**
     * FR-17, FR-19: a negotiating deal starts when its terms lock, or is cancelled. The moves of
     * deliverables, payments and disputes arrive with THE-19, THE-20 and THE-23; the database
     * guard (V017) allows a party the same two moves.
     */
    public boolean canMoveTo(DealState next) {
        return this == NEGOTIATING && (next == ACTIVE || next == CANCELLED);
    }

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<DealState> parse(String json) {
        for (DealState state : values()) {
            if (state.json().equals(json)) {
                return Optional.of(state);
            }
        }
        return Optional.empty();
    }
}
