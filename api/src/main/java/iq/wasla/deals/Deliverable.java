package iq.wasla.deals;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import iq.wasla.common.persistence.BaseEntity;
import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;

import org.hibernate.annotations.Immutable;

/** One piece of content a deal asks for, created by the database when the terms lock. Read-only until THE-19. */
@Entity
@Immutable
@Table(name = "deliverables")
public class Deliverable extends BaseEntity {

    @Column(name = "deal_id", nullable = false)
    private UUID dealId;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DeliverableFormat type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Platform platform;

    @Column(name = "due_date", nullable = false)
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
