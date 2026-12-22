package iq.wasla.payments;

import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonValue;

/** Must match the check constraint on payments.state. "Overdue" is worked out, never stored. */
public enum PaymentState {
    PENDING,
    MARKED_PAID,
    CONFIRMED;

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }
}
