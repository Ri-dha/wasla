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

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }
}
