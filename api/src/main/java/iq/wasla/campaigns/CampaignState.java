package iq.wasla.campaigns;

import java.util.Locale;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonValue;

/** Must match the check constraint on campaigns.state. */
public enum CampaignState {
    DRAFT,
    OPEN,
    CLOSED,
    COMPLETED;

    /** FR-09: draft, open, closed, completed, one step at a time; nothing reopens. */
    public boolean canMoveTo(CampaignState next) {
        return next.ordinal() == ordinal() + 1;
    }

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<CampaignState> parse(String json) {
        for (CampaignState state : values()) {
            if (state.json().equals(json)) {
                return Optional.of(state);
            }
        }
        return Optional.empty();
    }
}
