package iq.wasla.accounts;

import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonValue;

public enum UserStatus {
    ACTIVE,
    SUSPENDED,
    DELETED;

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }
}
