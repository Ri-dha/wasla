package iq.wasla.notifications;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** FR-30: a user's email switches, one row per topic they have set. No row means on. Call inside a transaction. */
@Component
class NotificationPrefs {

    private final JdbcTemplate jdbc;

    NotificationPrefs(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Map<NotificationTopic, Boolean> of(UUID userId) {
        Map<NotificationTopic, Boolean> prefs = new EnumMap<>(NotificationTopic.class);
        NotificationTopic.SWITCHABLE.forEach(topic -> prefs.put(topic, true));
        jdbc.query("select topic, email from notification_prefs where user_id = ?",
                row -> {
                    prefs.put(NotificationTopic.valueOf(row.getString(1).toUpperCase(java.util.Locale.ROOT)), row.getBoolean(2));
                }, userId);
        return prefs;
    }

    /** Account emails have no switch. */
    boolean emailOn(UUID userId, NotificationTopic topic) {
        if (topic == NotificationTopic.ACCOUNT) {
            return true;
        }
        return !Boolean.FALSE.equals(jdbc.query("select email from notification_prefs where user_id = ? and topic = ?",
                rows -> rows.next() ? rows.getBoolean(1) : null, userId, topic.json()));
    }

    void set(UUID userId, NotificationTopic topic, boolean email) {
        jdbc.update("""
                insert into notification_prefs (user_id, topic, email) values (?, ?, ?)
                on conflict (user_id, topic) do update set email = excluded.email, updated_at = now()
                """, userId, topic.json(), email);
    }
}
