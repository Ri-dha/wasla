package iq.wasla.payments;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import iq.wasla.common.persistence.BaseEntity;

/**
 * One instalment of a deal's price, created by the database when the terms lock. The brand marks it
 * paid, the creator confirms it; what it asks for never changes (V023).
 */
@Entity
@Table(name = "payments")
public class Payment extends BaseEntity {

    @Column(name = "deal_id", nullable = false, updatable = false)
    private UUID dealId;

    @Column(nullable = false, updatable = false)
    private int sequence;

    @Column(nullable = false, updatable = false)
    private long amount;

    @Column(nullable = false, updatable = false)
    private String currency;

    @Column(name = "due_date", nullable = false, updatable = false)
    private LocalDate dueDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentState state;

    @Enumerated(EnumType.STRING)
    @Column(name = "due_trigger", nullable = false, updatable = false)
    private PaymentTrigger trigger;

    private String reference;

    @Column(name = "receipt_file_id")
    private UUID receiptFileId;

    @Column(name = "marked_paid_at")
    private Instant markedPaidAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "not_received_note")
    private String notReceivedNote;

    @Column(name = "closed_by_admin_at", insertable = false, updatable = false)
    private Instant closedByAdminAt;

    protected Payment() {
    }

    /** FR-26: also clears the creator's "not received" note, which was about the earlier marking. */
    public void markPaid(String reference, UUID receiptFileId, Instant now) {
        this.state = PaymentState.MARKED_PAID;
        this.reference = reference;
        this.receiptFileId = receiptFileId;
        this.markedPaidAt = now;
        this.notReceivedNote = null;
    }

    public void takeBack() {
        this.state = PaymentState.PENDING;
        this.reference = null;
        this.receiptFileId = null;
        this.markedPaidAt = null;
    }

    public void reportNotReceived(String note) {
        takeBack();
        this.notReceivedNote = note;
    }

    public void confirm(Instant now) {
        this.state = PaymentState.CONFIRMED;
        this.confirmedAt = now;
    }

    /**
     * The day the system confirms a payment left at marked paid: {@code days} days after the day
     * its clock started, in {@code zone}. Null unless it is marked paid.
     */
    public LocalDate autoConfirmsOn(int days, ZoneId zone, Instant workResumedAt) {
        return state != PaymentState.MARKED_PAID ? null
                : LocalDate.ofInstant(confirmClockStart(workResumedAt), zone).plusDays(days);
    }

    /**
     * FR-26, FR-24: the clock starts when the payment is marked paid, and again when its deal comes
     * back to work from a dispute ({@code workResumedAt}, null if it never did).
     */
    public Instant confirmClockStart(Instant workResumedAt) {
        return workResumedAt != null && workResumedAt.isAfter(markedPaidAt) ? workResumedAt : markedPaidAt;
    }

    /** PRD P3: a pending payment is overdue from the day after its due date. A closed payment is owed no more. */
    public boolean isOverdue(LocalDate today) {
        return state == PaymentState.PENDING && closedByAdminAt == null && dueDate.isBefore(today);
    }

    /** FR-24: closed as it stood when an admin settled its deal's dispute as completed or cancelled. */
    public boolean isClosedByAdmin() {
        return closedByAdminAt != null;
    }

    public Instant getClosedByAdminAt() {
        return closedByAdminAt;
    }

    public UUID getDealId() {
        return dealId;
    }

    public int getSequence() {
        return sequence;
    }

    public long getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public PaymentState getState() {
        return state;
    }

    public PaymentTrigger getTrigger() {
        return trigger;
    }

    public String getReference() {
        return reference;
    }

    public UUID getReceiptFileId() {
        return receiptFileId;
    }

    public Instant getMarkedPaidAt() {
        return markedPaidAt;
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    public String getNotReceivedNote() {
        return notReceivedNote;
    }
}
