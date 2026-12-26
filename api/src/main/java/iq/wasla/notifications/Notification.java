package iq.wasla.notifications;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One notice as the database wrote it. Read only here: marking read is an update by query. */
@Entity
@Immutable
@Table(name = "notifications")
public class Notification {

    @Id
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    private String kind;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String params;

    @Column(name = "campaign_id")
    private UUID campaignId;

    @Column(name = "application_id")
    private UUID applicationId;

    @Column(name = "deal_id")
    private UUID dealId;

    @Column(name = "payment_id")
    private UUID paymentId;

    @Column(name = "deliverable_id")
    private UUID deliverableId;

    @Column(name = "read_at")
    private Instant readAt;

    @Column(name = "event_at")
    private Instant eventAt;

    protected Notification() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getKind() {
        return kind;
    }

    public String getParams() {
        return params;
    }

    public UUID getCampaignId() {
        return campaignId;
    }

    public UUID getApplicationId() {
        return applicationId;
    }

    public UUID getDealId() {
        return dealId;
    }

    public UUID getPaymentId() {
        return paymentId;
    }

    public UUID getDeliverableId() {
        return deliverableId;
    }

    public Instant getReadAt() {
        return readAt;
    }

    public Instant getEventAt() {
        return eventAt;
    }
}
