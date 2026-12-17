package iq.wasla.campaigns;

import java.util.Locale;
import java.util.Optional;

/** Must match the check constraint on campaigns.state. */
public enum CampaignState {
    DRAFT,
    OPEN,
    CLOSED,
    COMPLETED;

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
