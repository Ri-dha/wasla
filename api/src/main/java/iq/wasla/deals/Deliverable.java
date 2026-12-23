package iq.wasla.deals;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import iq.wasla.common.persistence.BaseEntity;
import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;

/** One piece of content a deal asks for, created by the database when the terms lock. */
@Entity
@Table(name = "deliverables")
public class Deliverable extends BaseEntity {

    @Column(name = "deal_id", nullable = false, updatable = false)
    private UUID dealId;

    @Column(nullable = false, updatable = false)
    private int position;

    @Column(nullable = false, updatable = false)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private DeliverableFormat type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Platform platform;

    @Column(name = "due_date", nullable = false, updatable = false)
    private LocalDate dueDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DeliverableState state;

    @Column(name = "post_url")
    private String postUrl;

    @Column(name = "screenshot_file_id")
    private UUID screenshotFileId;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "change_note")
    private String changeNote;

    protected Deliverable() {
    }

    /** FR-20: a new submission replaces the one before it; the brand's last note stays readable. */
    void submit(String postUrl, UUID screenshotFileId, Instant now) {
        this.state = DeliverableState.SUBMITTED;
        this.postUrl = postUrl;
        this.screenshotFileId = screenshotFileId;
        this.submittedAt = now;
    }

    void approve(Instant now) {
        this.state = DeliverableState.APPROVED;
        this.approvedAt = now;
    }

    void requestChanges(String note) {
        this.state = DeliverableState.CHANGES_REQUESTED;
        this.changeNote = note;
    }

    public boolean isOpen() {
        return state == DeliverableState.TODO || state == DeliverableState.CHANGES_REQUESTED;
    }

    /**
     * Whole days past the due date, 0 when on time: counted to today while the creator still has to
     * submit, and to the day of the submission after that. Days are days in {@code zone}.
     */
    public long daysLate(LocalDate today, ZoneId zone) {
        LocalDate reached = isOpen() || submittedAt == null ? today : LocalDate.ofInstant(submittedAt, zone);
        return Math.max(0, ChronoUnit.DAYS.between(dueDate, reached));
    }

    public UUID getDealId() {
        return dealId;
    }

    public int getPosition() {
        return position;
    }

    public String getTitle() {
        return title;
    }

    public DeliverableFormat getType() {
        return type;
    }

    public Platform getPlatform() {
        return platform;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public DeliverableState getState() {
        return state;
    }

    public String getPostUrl() {
        return postUrl;
    }

    public UUID getScreenshotFileId() {
        return screenshotFileId;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public String getChangeNote() {
        return changeNote;
    }
}
