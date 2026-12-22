package iq.wasla.campaigns;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import iq.wasla.common.persistence.BaseEntity;

/** One creator's application or invitation to one campaign; there is at most one row per pair. */
@Entity
@Table(name = "applications")
public class Application extends BaseEntity {

    @Column(name = "campaign_id", nullable = false, updatable = false)
    private UUID campaignId;

    @Column(name = "creator_profile_id", nullable = false, updatable = false)
    private UUID creatorProfileId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ApplicationState state = ApplicationState.APPLIED;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private ApplicationOrigin origin = ApplicationOrigin.APPLICATION;

    @Column(nullable = false)
    private String pitch;

    @Column(name = "proposed_price")
    private Long proposedPrice;

    @Column(name = "applied_at", nullable = false)
    private Instant appliedAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "seen_by_brand", nullable = false)
    private boolean seenByBrand;

    protected Application() {
    }

    Application(UUID campaignId, UUID creatorProfileId, String pitch, long proposedPrice, Instant now) {
        this.campaignId = campaignId;
        this.creatorProfileId = creatorProfileId;
        send(pitch, proposedPrice, now);
    }

    /** FR-14: the brand's invitation; the creator has not named a price yet. */
    static Application invitation(UUID campaignId, UUID creatorProfileId, Instant now) {
        Application invitation = new Application();
        invitation.campaignId = campaignId;
        invitation.creatorProfileId = creatorProfileId;
        invitation.state = ApplicationState.INVITED;
        invitation.origin = ApplicationOrigin.INVITATION;
        invitation.pitch = "";
        invitation.appliedAt = now;
        invitation.seenByBrand = true;
        return invitation;
    }

    /** A withdrawn application, or a declined invitation, sent again: the brand gets it as a new one. */
    void send(String pitch, long proposedPrice, Instant now) {
        this.state = ApplicationState.APPLIED;
        this.pitch = pitch;
        this.proposedPrice = proposedPrice;
        this.appliedAt = now;
        this.decidedAt = null;
        this.seenByBrand = false;
    }

    void withdraw(Instant now) {
        this.state = ApplicationState.WITHDRAWN;
        this.decidedAt = now;
    }

    void acceptInvitation(long proposedPrice, Instant now) {
        this.state = ApplicationState.ACCEPTED;
        this.proposedPrice = proposedPrice;
        this.decidedAt = now;
    }

    void declineInvitation(Instant now) {
        this.state = ApplicationState.DECLINED;
        this.decidedAt = now;
    }

    /** The brand's move; accepting and rejecting are decisions, the shortlist is not. */
    void review(ApplicationState next, Instant now) {
        this.state = next;
        this.decidedAt = next == ApplicationState.ACCEPTED || next == ApplicationState.REJECTED ? now : null;
        this.seenByBrand = true;
    }

    public UUID getCampaignId() {
        return campaignId;
    }

    public UUID getCreatorProfileId() {
        return creatorProfileId;
    }

    public ApplicationState getState() {
        return state;
    }

    public ApplicationOrigin getOrigin() {
        return origin;
    }

    public String getPitch() {
        return pitch;
    }

    public Long getProposedPrice() {
        return proposedPrice;
    }

    public Instant getAppliedAt() {
        return appliedAt;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public boolean isSeenByBrand() {
        return seenByBrand;
    }
}
