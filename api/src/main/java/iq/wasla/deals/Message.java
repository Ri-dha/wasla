package iq.wasla.deals;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

/**
 * One message of a deal's thread, or a system line. Never changed after it is written. The API
 * writes only what a person sends; the database writes the system lines and dates every row.
 */
@Entity
@Table(name = "messages")
public class Message {

    @Id
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Generated(event = EventType.INSERT)
    @Column(insertable = false, updatable = false)
    private Long seq;

    @Column(name = "deal_id", nullable = false, updatable = false)
    private UUID dealId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private MessageKind kind;

    @Column(name = "author_user_id", updatable = false)
    private UUID authorUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "author_party", updatable = false)
    private Party authorParty;

    @Column(nullable = false, updatable = false)
    private String body;

    @Column(name = "system_event", insertable = false, updatable = false)
    private String systemEvent;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "system_params", insertable = false, updatable = false, columnDefinition = "jsonb")
    private String systemParams;

    @Generated(event = EventType.INSERT)
    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;

    @ElementCollection
    @CollectionTable(name = "message_attachments", joinColumns = @JoinColumn(name = "message_id"))
    @OrderColumn(name = "position")
    @Column(name = "file_id", nullable = false)
    @BatchSize(size = 100)
    private List<UUID> attachmentFileIds = new ArrayList<>();

    protected Message() {
    }

    /** What a party sends. */
    Message(UUID dealId, UUID authorUserId, Party authorParty, String body, List<UUID> attachmentFileIds) {
        this.dealId = dealId;
        this.kind = MessageKind.USER;
        this.authorUserId = authorUserId;
        this.authorParty = authorParty;
        this.body = body;
        this.attachmentFileIds = new ArrayList<>(attachmentFileIds);
    }

    public UUID getId() {
        return id;
    }

    public Long getSeq() {
        return seq;
    }

    public UUID getDealId() {
        return dealId;
    }

    public MessageKind getKind() {
        return kind;
    }

    public UUID getAuthorUserId() {
        return authorUserId;
    }

    public Party getAuthorParty() {
        return authorParty;
    }

    public String getBody() {
        return body;
    }

    public String getSystemEvent() {
        return systemEvent;
    }

    public String getSystemParams() {
        return systemParams;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public List<UUID> getAttachmentFileIds() {
        return attachmentFileIds;
    }
}
