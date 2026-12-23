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
     * it was marked, in {@code zone}. Null unless it is marked paid.
     */
    public LocalDate autoConfirmsOn(int days, ZoneId zone) {
        return state != PaymentState.MARKED_PAID ? null : LocalDate.ofInstant(markedPaidAt, zone).plusDays(days);
    }

    /** PRD P3: a pending payment is overdue from the day after its due date. */
    public boolean isOverdue(LocalDate today) {
        return state == PaymentState.PENDING && dueDate.isBefore(today);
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
