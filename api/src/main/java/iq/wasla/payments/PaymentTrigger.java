package iq.wasla.payments;

import java.util.Locale;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonValue;

/** Must match the check constraint on payments.due_trigger. */
public enum PaymentTrigger {
    ON_START,
    AFTER_APPROVAL,
    ON_DATE;

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<PaymentTrigger> parse(String json) {
        for (PaymentTrigger value : values()) {
            if (value.json().equals(json)) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }
}
