package iq.wasla.profiles;

import java.util.Locale;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonValue;

/** Must match the check constraint on rate_cards.format. */
public enum DeliverableFormat {
    POST,
    REEL,
    STORY,
    VIDEO;

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<DeliverableFormat> parse(String json) {
        for (DeliverableFormat format : values()) {
            if (format.json().equals(json)) {
                return Optional.of(format);
            }
        }
        return Optional.empty();
    }
}
