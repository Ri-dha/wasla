package iq.wasla.profiles;

import java.util.Locale;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonValue;

/** Must match the check constraint on rate_cards.platform. */
public enum Platform {
    INSTAGRAM,
    TIKTOK,
    YOUTUBE;

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Platform> parse(String json) {
        for (Platform platform : values()) {
            if (platform.json().equals(json)) {
                return Optional.of(platform);
            }
        }
        return Optional.empty();
    }
}
