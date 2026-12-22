package iq.wasla.deals;

import java.util.Locale;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonValue;

/** Must match the check constraint on contract_terms.edited_by. */
public enum TermsEditor {
    SYSTEM,
    BRAND,
    CREATOR;

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<TermsEditor> parse(String json) {
        for (TermsEditor value : values()) {
            if (value.json().equals(json)) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }
}
