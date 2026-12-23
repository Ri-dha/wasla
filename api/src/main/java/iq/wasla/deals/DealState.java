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
     * FR-17, FR-19, FR-20, FR-21: a negotiating deal starts when its terms lock, or is cancelled; a
     * running deal is in review while a deliverable waits for the brand and active otherwise. The
     * moves of payments and disputes arrive with THE-20 and THE-23; the database guard (V022)
     * allows a party the same moves.
     */
    public boolean canMoveTo(DealState next) {
        return switch (this) {
            case NEGOTIATING -> next == ACTIVE || next == CANCELLED;
            case ACTIVE -> next == IN_REVIEW;
            case IN_REVIEW -> next == ACTIVE;
            default -> false;
        };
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
