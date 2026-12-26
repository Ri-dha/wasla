package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import iq.wasla.accounts.User;
import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** NFR-03, FR-03, FR-23: row-level security on messages (V024), their attachments (V025) and read marks (V026). */
class MessageRlsIT extends DealRlsSupport {

    private static final String SEND = "insert into messages (deal_id, kind, author_user_id, author_party, body) values (?, 'USER', ?, ?, 'Hello')";
    private static final String SYSTEM_LINE = "insert into messages (deal_id, kind, system_event, system_params) values (?, 'SYSTEM', 'deal_completed', '{}'::jsonb)";
    private static final String ATTACH = "insert into message_attachments (message_id, position, file_id) values (?, ?, ?)";
    private static final String MARK = "insert into deal_read_marks (deal_id, user_id, last_read_at) values (?, ?, now())";

    @Test
    @DisplayName("NFR-03, FR-03: the two parties read a deal's messages; a third brand, a third creator and an admin read none")
    void onlyThePartiesRead() {
        UUID deal = lockedDeal();
        send(brand, "BRAND", deal);

        for (User reader : new User[] {brand, creator}) {
            signInAs(reader);
            assertThat(userMessages(deal)).isOne();
        }
        for (User stranger : new User[] {otherBrand, otherCreator}) {
            signInAs(stranger);
            assertThat(count("select count(*) from messages")).isZero();
        }
        // Other tests leave disputed deals behind, which an admin reads.
        signInAs(admin);
        assertThat(count("select count(*) from messages where deal_id = ?", deal)).isZero();
        clearSecurityContext();
        assertThat(count("select count(*) from messages")).isZero();
    }

    @Test
    @DisplayName("FR-03: an admin reads a thread only while its deal is disputed, and writes nothing in it")
    void adminReadsOnlyADisputedDeal() {
        UUID deal = lockedDeal();
        send(brand, "BRAND", deal);

        signInAs(admin);
        assertThat(userMessages(deal)).isZero();
        asSystem("update deals set state = 'DISPUTED' where id = ?", deal);
        assertThat(userMessages(deal)).isOne();
        assertThatThrownBy(() -> update(SEND, deal, admin.getId(), "BRAND")).rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> update(SYSTEM_LINE, deal)).rootCause().hasMessageContaining("row-level security");
        signInAs(otherBrand);
        assertThat(userMessages(deal)).isZero();

        asSystem("update deals set state = 'ACTIVE' where id = ?", deal);
        signInAs(admin);
        assertThat(userMessages(deal)).isZero();
    }

    @Test
    @DisplayName("NFR-03, FR-23: a party writes only as itself: not as the other side, not for another user, and never a system line; a stranger writes nothing")
    void aPartyWritesOnlyAsItself() {
        UUID deal = lockedDeal();

        signInAs(brand);
        assertThat(update(SEND, deal, brand.getId(), "BRAND")).isOne();
        assertThatThrownBy(() -> update(SEND, deal, brand.getId(), "CREATOR")).rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> update(SEND, deal, creator.getId(), "CREATOR")).rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> update(SEND, deal, creator.getId(), "BRAND")).rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> update(SYSTEM_LINE, deal)).rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> update(
                "insert into messages (deal_id, kind, author_user_id, author_party, system_event, system_params) values (?, 'SYSTEM', ?, 'BRAND', 'payment_confirmed', '{}'::jsonb)",
                deal, brand.getId())).rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> update(
                "insert into messages (deal_id, kind, author_user_id, author_party, body, system_event, system_params) values (?, 'USER', ?, 'BRAND', 'Hi', 'payment_confirmed', '{}'::jsonb)",
                deal, brand.getId())).rootCause().hasMessageContaining("messages_user_shape");

        signInAs(creator);
        assertThat(update(SEND, deal, creator.getId(), "CREATOR")).isOne();
        assertThatThrownBy(() -> update(SEND, deal, creator.getId(), "BRAND")).rootCause().hasMessageContaining("row-level security");

        for (User stranger : new User[] {otherBrand, otherCreator}) {
            signInAs(stranger);
            String party = stranger == otherBrand ? "BRAND" : "CREATOR";
            assertThatThrownBy(() -> update(SEND, deal, stranger.getId(), party)).rootCause().hasMessageContaining("row-level security");
        }
        assertThat(RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select count(*) from messages where deal_id = ? and kind = 'USER'", Integer.class, deal))).isEqualTo(2);
    }

    @Test
    @DisplayName("FR-23: a party writes only while the deal is negotiating, active or in review")
    void onlyWhileTheDealIsOpen() {
        UUID deal = lockedDeal();
        signInAs(creator);

        for (String state : new String[] {"ACTIVE", "IN_REVIEW"}) {
            asSystem("update deals set state = ? where id = ?", state, deal);
            assertThat(update(SEND, deal, creator.getId(), "CREATOR")).isOne();
        }
        asSystem("update deals set state = 'DISPUTED' where id = ?", deal);
        assertThatThrownBy(() -> update(SEND, deal, creator.getId(), "CREATOR")).rootCause().hasMessageContaining("row-level security");
        asSystem("update deals set state = 'ACTIVE' where id = ?", deal);
        asSystem("update deals set state = 'COMPLETED', completed_at = now() where id = ?", deal);
        assertThatThrownBy(() -> update(SEND, deal, creator.getId(), "CREATOR")).rootCause().hasMessageContaining("row-level security");
        assertThat(userMessages(deal)).isEqualTo(2);
    }

    @Test
    @DisplayName("FR-23: a party writes in a negotiating deal and no longer in a cancelled one")
    void notInACancelledDeal() {
        UUID deal = deal();
        firstTerms(deal);
        signInAs(brand);

        assertThat(update(SEND, deal, brand.getId(), "BRAND")).isOne();
        asSystem("update deals set state = 'CANCELLED', cancelled_at = now() where id = ?", deal);
        assertThatThrownBy(() -> update(SEND, deal, brand.getId(), "BRAND")).rootCause().hasMessageContaining("row-level security");
        assertThat(userMessages(deal)).isOne();
    }

    @Test
    @DisplayName("NFR-03: nobody changes or deletes a message, system code included; the database dates a message itself")
    void noUpdateNoDelete() {
        UUID deal = lockedDeal();
        signInAs(brand);
        update("insert into messages (deal_id, kind, author_user_id, author_party, body, created_at) values (?, 'USER', ?, 'BRAND', 'Old', '2001-01-01T00:00:00Z')",
                deal, brand.getId());
        assertThat(count("select count(*) from messages where deal_id = ? and kind = 'USER' and created_at > now() - interval '1 minute'", deal)).isOne();

        for (User user : new User[] {brand, creator, admin, otherBrand}) {
            signInAs(user);
            assertThatThrownBy(() -> update("update messages set body = 'Changed' where deal_id = ?", deal))
                    .rootCause().hasMessageContaining("permission denied");
            assertThatThrownBy(() -> update("delete from messages where deal_id = ?", deal))
                    .rootCause().hasMessageContaining("permission denied");
        }
        clearSecurityContext();
        assertThatThrownBy(() -> asSystem("update messages set body = 'Changed' where deal_id = ?", deal))
                .rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> asSystem("delete from messages where deal_id = ?", deal))
                .rootCause().hasMessageContaining("permission denied");
    }

    @Test
    @DisplayName("FR-03, FR-23, NFR-03: an attachment is a file its author uploaded for that, attached with the message; whoever reads the thread reads it, an admin only on a disputed deal")
    void attachmentFollowsItsMessage() {
        UUID deal = lockedDeal();
        UUID attachment = file(creator, "MESSAGE_ATTACHMENT");
        UUID loose = file(creator, "MESSAGE_ATTACHMENT");
        UUID avatar = file(creator, "AVATAR");
        UUID foreign = file(otherCreator, "MESSAGE_ATTACHMENT");

        signInAs(brand);
        assertThat(readsFile(attachment)).isFalse();

        signInAs(creator);
        for (UUID refused : new UUID[] {avatar, foreign}) {
            assertThatThrownBy(() -> sendWith(creator, "CREATOR", deal, refused)).rootCause().hasMessageContaining("row-level security");
        }
        UUID message = sendWith(creator, "CREATOR", deal, attachment);
        assertThatThrownBy(() -> update(ATTACH, message, 1, loose)).rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> sendWith(creator, "CREATOR", deal, attachment)).rootCause().hasMessageContaining("message_attachments_file_key");

        signInAs(brand);
        UUID brandsFile = file(brand, "MESSAGE_ATTACHMENT");
        assertThatThrownBy(() -> update(ATTACH, message, 1, brandsFile)).rootCause().hasMessageContaining("row-level security");

        for (User reader : new User[] {brand, creator}) {
            signInAs(reader);
            assertThat(readsFile(attachment)).isTrue();
            assertThat(count("select count(*) from message_attachments where message_id = ?", message)).isOne();
            assertThatThrownBy(() -> update("update message_attachments set position = 2 where message_id = ?", message))
                    .rootCause().hasMessageContaining("permission denied");
            assertThatThrownBy(() -> update("delete from message_attachments where message_id = ?", message))
                    .rootCause().hasMessageContaining("permission denied");
        }
        for (User stranger : new User[] {otherBrand, otherCreator, admin}) {
            signInAs(stranger);
            assertThat(readsFile(attachment)).isFalse();
            assertThat(count("select count(*) from message_attachments where message_id = ?", message)).isZero();
        }
        signInAs(brand);
        assertThat(readsFile(loose)).isFalse();
        clearSecurityContext();
        assertThat(readsFile(attachment)).isFalse();

        asSystem("update deals set state = 'DISPUTED' where id = ?", deal);
        signInAs(admin);
        assertThat(readsFile(attachment)).isTrue();
        assertThat(readsFile(loose)).isFalse();
        assertThat(readsFile(avatar)).isTrue();
        signInAs(otherBrand);
        assertThat(readsFile(attachment)).isFalse();
    }

    @Test
    @DisplayName("NFR-03: a read mark belongs to its user: a party reads and writes only its own, on its own deal, and deletes none")
    void readMarkBelongsToItsUser() {
        UUID deal = lockedDeal();

        signInAs(brand);
        assertThat(update(MARK, deal, brand.getId())).isOne();
        assertThatThrownBy(() -> update(MARK, deal, creator.getId())).rootCause().hasMessageContaining("row-level security");
        signInAs(creator);
        assertThat(update(MARK, deal, creator.getId())).isOne();
        assertThat(count("select count(*) from deal_read_marks")).isOne();
        assertThat(update("update deal_read_marks set last_read_at = now() where deal_id = ?", deal)).isOne();
        assertThatThrownBy(() -> update("update deal_read_marks set user_id = ? where deal_id = ?", brand.getId(), deal))
                .rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> update("delete from deal_read_marks where deal_id = ?", deal))
                .rootCause().hasMessageContaining("permission denied");

        for (User outsider : new User[] {otherBrand, otherCreator, admin}) {
            signInAs(outsider);
            assertThat(count("select count(*) from deal_read_marks")).isZero();
            assertThat(update("update deal_read_marks set last_read_at = now() where deal_id = ?", deal)).isZero();
            assertThatThrownBy(() -> update(MARK, deal, outsider.getId())).rootCause().hasMessageContaining("row-level security");
        }
    }

    @Test
    @DisplayName("NFR-03, FR-23: a party cannot have a system line written for it: the function that takes an event is closed to it, and the opening line is written once, by the database")
    void noSystemLineThroughTheFunctions() {
        UUID deal = lockedDeal();
        assertThat(systemLines(deal, "deal_created")).isOne();

        for (User user : new User[] {brand, creator, admin, otherBrand}) {
            signInAs(user);
            assertThatThrownBy(() -> count("select count(app.write_system_line(?, 'payment_confirmed', 'CREATOR', '{}'::jsonb))", deal))
                    .rootCause().hasMessageContaining("permission denied");
        }
        asOwner("delete from messages where deal_id = '" + deal + "'");
        for (User party : new User[] {brand, creator}) {
            signInAs(party);
            assertThatThrownBy(() -> count("select count(app.write_opening_line(?))", deal))
                    .rootCause().hasMessageContaining("row-level security");
        }
        clearSecurityContext();
        assertThat(systemLines(deal, "deal_created")).isZero();
    }

    @Test
    @DisplayName("FR-23: a line is written by the move itself: a party's own acceptance, as that party; a move the database refuses leaves none")
    void linesFollowTheMove() {
        UUID deal = deal();
        firstTerms(deal);
        signInAs(brand);
        update("update contract_terms set accepted_by_brand_at = now() where deal_id = ?", deal);
        assertThatThrownBy(() -> update("update deals set state = 'COMPLETED', completed_at = now() where id = ?", deal))
                .rootCause().hasMessageContaining("only the system completes a deal");
        clearSecurityContext();

        assertThat(systemLines(deal, "deal_completed")).isZero();
        assertThat(RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select author_party || ' ' || author_user_id from messages where deal_id = ? and system_event = 'terms_accepted'",
                String.class, deal))).isEqualTo("BRAND " + brand.getId());
    }

    private Integer systemLines(UUID deal, String event) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select count(*) from messages where deal_id = ? and system_event = ?", Integer.class, deal, event));
    }

    @AfterEach
    void deleteFiles() {
        asSystem("delete from files where owner_id in (?, ?, ?)", creator.getId(), otherCreator.getId(), brand.getId());
    }

    private void send(User author, String party, UUID deal) {
        signInAs(author);
        update(SEND, deal, author.getId(), party);
        clearSecurityContext();
    }

    /** A message and its attachment in one transaction, as the API writes them. */
    private UUID sendWith(User author, String party, UUID deal, UUID file) {
        return tx.execute(s -> {
            UUID message = jdbc.queryForObject(SEND + " returning id", UUID.class, deal, author.getId(), party);
            jdbc.update(ATTACH, message, 0, file);
            return message;
        });
    }

    private Integer userMessages(UUID deal) {
        return count("select count(*) from messages where deal_id = ? and kind = 'USER'", deal);
    }

    private UUID file(User owner, String purpose) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("""
                insert into files (owner_id, purpose, object_key, original_name, content_type, size_bytes)
                values (?, ?, ?, 'shot.png', 'image/png', 10) returning id
                """, UUID.class, owner.getId(), purpose, "test/" + UUID.randomUUID()));
    }

    private boolean readsFile(UUID fileId) {
        return count("select count(*) from files where id = ?", fileId) == 1;
    }
}
