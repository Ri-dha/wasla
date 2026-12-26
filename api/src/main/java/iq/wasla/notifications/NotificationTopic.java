package iq.wasla.notifications;

import java.util.List;
import java.util.Locale;

/** What a user turns emails on and off by. ACCOUNT has no switch: its emails are always sent. */
public enum NotificationTopic {
    APPLICATIONS, TERMS, DELIVERABLES, PAYMENTS, MESSAGES, ACCOUNT;

    static final List<NotificationTopic> SWITCHABLE = List.of(APPLICATIONS, TERMS, DELIVERABLES, PAYMENTS, MESSAGES);

    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }
}
