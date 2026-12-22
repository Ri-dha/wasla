package iq.wasla.deals;

import java.util.Locale;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonValue;

/** Must match the check constraint on contract_terms.usage_rights. */
public enum UsageRights {
    ORGANIC_REPOST_3M,
    PAID_ADS_3M,
    CREATOR_ONLY;

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<UsageRights> parse(String json) {
        for (UsageRights value : values()) {
            if (value.json().equals(json)) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }
}
