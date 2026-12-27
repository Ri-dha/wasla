package iq.wasla.deals;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import iq.wasla.common.persistence.BaseEntity;

import org.hibernate.annotations.Immutable;

/**
 * FR-24: one dispute of a deal, open until it has an outcome. Written only by the database
 * functions of V033; a deal may be disputed again after it went back to work.
 */
@Entity
@Immutable
@Table(name = "deal_disputes")
public class DealDispute extends BaseEntity {

    @Column(name = "deal_id", nullable = false, updatable = false)
    private UUID dealId;

    @Column(name = "raised_by", nullable = false, updatable = false)
    private UUID raisedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "raised_party", nullable = false, updatable = false)
    private Party raisedParty;

    @Column(nullable = false, updatable = false)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "state_before", nullable = false, updatable = false)
    private DealState stateBefore;

    @Column(name = "raised_at", nullable = false, updatable = false)
    private Instant raisedAt;

    @Enumerated(EnumType.STRING)
    private DisputeOutcome outcome;

    private String note;

    @Column(name = "settled_at")
    private Instant settledAt;

    protected DealDispute() {
    }

    public UUID getDealId() {
        return dealId;
    }

    public UUID getRaisedBy() {
        return raisedBy;
    }

    public Party getRaisedParty() {
        return raisedParty;
    }

    public String getReason() {
        return reason;
    }

    public DealState getStateBefore() {
        return stateBefore;
    }

    public Instant getRaisedAt() {
        return raisedAt;
    }

    /** Null while the dispute is open. */
    public DisputeOutcome getOutcome() {
        return outcome;
    }

    public String getNote() {
        return note;
    }

    public Instant getSettledAt() {
        return settledAt;
    }
}
