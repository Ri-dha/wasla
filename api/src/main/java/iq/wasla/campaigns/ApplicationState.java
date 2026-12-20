package iq.wasla.campaigns;

import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonValue;

/** Must match the check constraint on applications.state. */
public enum ApplicationState {
    INVITED,
    APPLIED,
    SHORTLISTED,
    ACCEPTED,
    REJECTED,
    DECLINED,
    WITHDRAWN;

    /** A creator may take back an application the brand has not decided on. */
    public boolean canWithdraw() {
        return this == APPLIED || this == SHORTLISTED;
    }

    /** FR-13: what the campaign's brand may do; the database guard (V013) allows the same moves. */
    public boolean canBrandMoveTo(ApplicationState next) {
        return switch (this) {
            case APPLIED -> next == SHORTLISTED || next == ACCEPTED || next == REJECTED;
            case SHORTLISTED -> next == APPLIED || next == ACCEPTED || next == REJECTED;
            default -> false;
        };
    }

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }
}
