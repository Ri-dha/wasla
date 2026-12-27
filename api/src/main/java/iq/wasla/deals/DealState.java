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
     * running deal is in review while a deliverable waits for the brand and active otherwise.
     * FR-22: an active deal completes, which only the system does. The database guard allows the
     * same moves. FR-24: the moves into and out of a dispute are not made here but by the database
     * functions of V033, through {@link DisputeService}.
     */
    public boolean canMoveTo(DealState next) {
        return switch (this) {
            case NEGOTIATING -> next == ACTIVE || next == CANCELLED;
            case ACTIVE -> next == IN_REVIEW || next == COMPLETED;
            case IN_REVIEW -> next == ACTIVE;
            default -> false;
        };
    }

    /** FR-24: a dispute is raised only on a running deal. */
    public boolean canBeDisputed() {
        return this == ACTIVE || this == IN_REVIEW;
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
