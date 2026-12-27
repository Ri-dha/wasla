package iq.wasla.deals;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import iq.wasla.common.persistence.BaseEntity;
import iq.wasla.profiles.BrandRefView;
import iq.wasla.profiles.CreatorRefView;

/** The agreement one accepted application or invitation leads to; there is at most one per application. */
@Entity
@Table(name = "deals")
public class Deal extends BaseEntity {

    @Column(name = "campaign_id", nullable = false, updatable = false)
    private UUID campaignId;

    @Column(name = "brand_profile_id", nullable = false, updatable = false)
    private UUID brandProfileId;

    @Column(name = "creator_profile_id", nullable = false, updatable = false)
    private UUID creatorProfileId;

    @Column(name = "application_id", nullable = false, updatable = false)
    private UUID applicationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DealState state = DealState.NEGOTIATING;

    @Column(name = "current_version", nullable = false)
    private int currentVersion = 1;

    @Column(name = "locked_version")
    private Integer lockedVersion;

    @Column(name = "revisions_used", nullable = false)
    private int revisionsUsed;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "dispute_reason", insertable = false, updatable = false)
    private String disputeReason;

    @Column(name = "dispute_raised_by", insertable = false, updatable = false)
    private UUID disputeRaisedBy;

    @Column(name = "dispute_raised_at", insertable = false, updatable = false)
    private Instant disputeRaisedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "state_before_dispute", insertable = false, updatable = false)
    private DealState stateBeforeDispute;

    @Column(name = "work_resumed_at", insertable = false, updatable = false)
    private Instant workResumedAt;

    @Column(name = "kept_brand_name", insertable = false, updatable = false)
    private String keptBrandName;

    @Column(name = "kept_creator_name", insertable = false, updatable = false)
    private String keptCreatorName;

    protected Deal() {
    }

    Deal(UUID campaignId, UUID brandProfileId, UUID creatorProfileId, UUID applicationId) {
        this.campaignId = campaignId;
        this.brandProfileId = brandProfileId;
        this.creatorProfileId = creatorProfileId;
        this.applicationId = applicationId;
    }

    void newVersion(int version) {
        this.currentVersion = version;
    }

    /** Only {@link DealStateMachine} calls this. */
    void enter(DealState next, Instant now) {
        if (state == DealState.NEGOTIATING && next == DealState.ACTIVE) {
            lockedVersion = currentVersion;
            startedAt = now;
        } else if (next == DealState.CANCELLED) {
            cancelledAt = now;
        } else if (next == DealState.COMPLETED) {
            completedAt = now;
        }
        state = next;
    }

    void useRevision() {
        revisionsUsed++;
    }

    /** The brand as this deal shows it: with the name it had, if its account was deleted since (V032). */
    BrandRefView shown(BrandRefView brand) {
        return brand != null && brand.deleted() && keptBrandName != null ? brand.withName(keptBrandName) : brand;
    }

    CreatorRefView shown(CreatorRefView creator) {
        return creator != null && creator.deleted() && keptCreatorName != null ? creator.withName(keptCreatorName) : creator;
    }

    public UUID getCampaignId() {
        return campaignId;
    }

    public UUID getBrandProfileId() {
        return brandProfileId;
    }

    public UUID getCreatorProfileId() {
        return creatorProfileId;
    }

    public UUID getApplicationId() {
        return applicationId;
    }

    public DealState getState() {
        return state;
    }

    public int getCurrentVersion() {
        return currentVersion;
    }

    public int getRevisionsUsed() {
        return revisionsUsed;
    }

    public Integer getLockedVersion() {
        return lockedVersion;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public String getDisputeReason() {
        return disputeReason;
    }

    public UUID getDisputeRaisedBy() {
        return disputeRaisedBy;
    }

    public Instant getDisputeRaisedAt() {
        return disputeRaisedAt;
    }

    public DealState getStateBeforeDispute() {
        return stateBeforeDispute;
    }

    /** When the deal last went back to work from a dispute; null if it never did. */
    public Instant getWorkResumedAt() {
        return workResumedAt;
    }
}
