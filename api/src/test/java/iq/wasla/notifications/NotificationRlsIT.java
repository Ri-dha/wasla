package iq.wasla.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import iq.wasla.accounts.User;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.deals.DealRlsSupport;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** NFR-03, FR-30: row-level security on notifications (V028) and notification_prefs (V030). */
class NotificationRlsIT extends DealRlsSupport {

    private static final String WRITE = "insert into notifications (user_id, kind) values (?, 'deal_completed')";
    private static final String PREF = "insert into notification_prefs (user_id, topic, email) values (?, 'payments', false)";

    @Test
    @DisplayName("NFR-03: a user reads only their own notifications; an admin and a signed-out request read nobody else's")
    void readsOnlyOwn() {
        UUID mine = notice(brand);
        notice(creator);

        signInAs(brand);
        assertThat(count("select count(*) from notifications")).isOne();
        assertThat(count("select count(*) from notifications where id = ?", mine)).isOne();
        signInAs(creator);
        assertThat(count("select count(*) from notifications where id = ?", mine)).isZero();
        signInAs(admin);
        assertThat(count("select count(*) from notifications where user_id in (?, ?)", brand.getId(), creator.getId())).isZero();
        clearSecurityContext();
        assertThat(count("select count(*) from notifications")).isZero();
    }

    @Test
    @DisplayName("NFR-03: a user marks only their own notification read, once, and changes nothing else on it")
    void marksOnlyOwnRead() {
        UUID mine = notice(brand);
        UUID theirs = notice(creator);

        signInAs(brand);
        assertThat(update("update notifications set read_at = now() where id = ?", theirs)).isZero();
        for (String change : new String[] {"kind = 'payment_confirmed'", "params = '{\"amount\": 1}'::jsonb", "user_id = '" + creator.getId() + "'",
                "email_state = 'SENT'", "deal_id = null, event_at = now()"}) {
            assertThatThrownBy(() -> update("update notifications set " + change + " where id = ?", mine))
                    .rootCause().hasMessageContaining("only marked read");
        }
        assertThat(update("update notifications set read_at = now() where id = ?", mine)).isOne();
        assertThatThrownBy(() -> update("update notifications set read_at = null where id = ?", mine))
                .rootCause().hasMessageContaining("only marked read");
        assertThat(RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select count(*) from notifications where id = ? and read_at is not null and kind = 'deal_completed'", Integer.class, mine))).isOne();
        assertThat(RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select count(*) from notifications where id = ? and read_at is null", Integer.class, theirs))).isOne();
    }

    @Test
    @DisplayName("NFR-03: no user writes a notification, for themselves or anyone, and nobody deletes one")
    void noUserWritesOrDeletes() {
        UUID mine = notice(brand);

        for (User user : new User[] {brand, creator, admin}) {
            signInAs(user);
            assertThatThrownBy(() -> update(WRITE, user.getId())).rootCause().hasMessageContaining("row-level security");
            assertThatThrownBy(() -> update(WRITE, brand.getId())).rootCause().hasMessageContaining("row-level security");
            assertThatThrownBy(() -> update("delete from notifications where id = ?", mine)).rootCause().hasMessageContaining("permission denied");
            assertThatThrownBy(() -> update("select app.notify(?, 'deal_completed', '{}'::jsonb)", brand.getId()))
                    .rootCause().hasMessageContaining("permission denied");
            assertThatThrownBy(() -> update("select app.payment_reminder(?, 'payment_overdue', '2027-01-01')", UUID.randomUUID()))
                    .rootCause().hasMessageContaining("only system code");
        }
        assertThatThrownBy(() -> RlsContext.asSystem(tx, () -> jdbc.update("delete from notifications where id = ?", mine)))
                .rootCause().hasMessageContaining("permission denied");
    }

    @Test
    @DisplayName("NFR-03, FR-30: the database writes the other side's notice while a party's own context is active, and none for the party")
    void aTriggerWritesForTheOtherSide() {
        UUID deal = lockedDeal();

        signInAs(creator);
        update("insert into messages (deal_id, kind, author_user_id, author_party, body) values (?, 'USER', ?, 'CREATOR', 'Hello')",
                deal, creator.getId());
        assertThat(count("select count(*) from notifications where deal_id = ? and kind = 'message_received'", deal)).isZero();

        signInAs(brand);
        assertThat(count("select count(*) from notifications where deal_id = ? and kind = 'message_received' and user_id = ?",
                deal, brand.getId())).isOne();
    }

    @Test
    @DisplayName("NFR-03, FR-30: a user reads and writes only their own email switches and deletes none")
    void prefsAreOwn() {
        signInAs(brand);
        assertThat(update(PREF, brand.getId())).isOne();
        assertThatThrownBy(() -> update(PREF, creator.getId())).rootCause().hasMessageContaining("row-level security");
        assertThat(update("update notification_prefs set email = true where user_id = ?", brand.getId())).isOne();
        assertThatThrownBy(() -> update("update notification_prefs set user_id = ? where user_id = ?", creator.getId(), brand.getId()))
                .rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> update("delete from notification_prefs where user_id = ?", brand.getId()))
                .rootCause().hasMessageContaining("permission denied");

        for (User other : new User[] {creator, admin}) {
            signInAs(other);
            assertThat(count("select count(*) from notification_prefs where user_id = ?", brand.getId())).isZero();
            assertThat(update("update notification_prefs set email = false where user_id = ?", brand.getId())).isZero();
        }
        clearSecurityContext();
        assertThat(count("select count(*) from notification_prefs")).isZero();
        assertThat(RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select email from notification_prefs where user_id = ?", Boolean.class, brand.getId()))).isTrue();
    }

    private UUID notice(User user) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(WRITE + " returning id", UUID.class, user.getId()));
    }
}
