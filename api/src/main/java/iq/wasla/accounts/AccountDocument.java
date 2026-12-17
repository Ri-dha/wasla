package iq.wasla.accounts;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import iq.wasla.common.persistence.BaseEntity;

@Entity
@Table(name = "account_documents")
public class AccountDocument extends BaseEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private DocumentKind kind;

    @Column(name = "file_id", nullable = false, updatable = false)
    private UUID fileId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DocumentDecision decision = DocumentDecision.PENDING;

    private String note;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    protected AccountDocument() {
    }

    public AccountDocument(UUID userId, DocumentKind kind, UUID fileId) {
        this.userId = userId;
        this.kind = kind;
        this.fileId = fileId;
    }

    public UUID getUserId() {
        return userId;
    }

    public DocumentKind getKind() {
        return kind;
    }

    public UUID getFileId() {
        return fileId;
    }

    public DocumentDecision getDecision() {
        return decision;
    }

    public String getNote() {
        return note;
    }

    public UUID getDecidedBy() {
        return decidedBy;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public void decide(DocumentDecision decision, String note, UUID decidedBy, Instant when) {
        this.decision = decision;
        this.note = note;
        this.decidedBy = decidedBy;
        this.decidedAt = when;
    }
}
