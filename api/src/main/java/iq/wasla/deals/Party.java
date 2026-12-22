package iq.wasla.deals;

import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonValue;

/** The two sides of a deal. */
public enum Party {
    BRAND,
    CREATOR;

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }
}
