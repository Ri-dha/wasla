package iq.wasla.campaigns;

import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonValue;

/** Must match the check constraint on applications.origin. */
public enum ApplicationOrigin {
    APPLICATION,
    INVITATION;

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }
}
