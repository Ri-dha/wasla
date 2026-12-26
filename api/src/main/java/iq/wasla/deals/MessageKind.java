package iq.wasla.deals;

import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonValue;

/** Must match the check constraint on messages.kind. */
public enum MessageKind {
    USER,
    SYSTEM;

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }
}
