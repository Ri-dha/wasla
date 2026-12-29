package iq.wasla.reports;

import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonValue;

/** Why a post that was never read has no numbers. Must match the check constraint on post_stats.unavailable. */
public enum PostUnavailable {
    NO_ACCOUNT,
    DISCONNECTED,
    NOT_FOUND;

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }
}
