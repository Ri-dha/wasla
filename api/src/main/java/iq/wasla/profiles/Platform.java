package iq.wasla.profiles;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonValue;

/** Must match the check constraint on rate_cards.platform. */
public enum Platform {
    INSTAGRAM(DeliverableFormat.POST, DeliverableFormat.REEL, DeliverableFormat.STORY),
    TIKTOK(DeliverableFormat.VIDEO),
    YOUTUBE(DeliverableFormat.VIDEO);

    private final Set<DeliverableFormat> formats;

    Platform(DeliverableFormat... formats) {
        this.formats = Set.of(formats);
    }

    /** The formats this platform has, as the website offers them. */
    public Set<DeliverableFormat> formats() {
        return formats;
    }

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
