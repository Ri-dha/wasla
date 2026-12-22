package iq.wasla.payments;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import iq.wasla.common.persistence.BaseEntity;

import org.hibernate.annotations.Immutable;

/** One instalment of a deal's price, created by the database when the terms lock. Read-only until THE-20. */
@Entity
@Immutable
@Table(name = "payments")
public class Payment extends BaseEntity {

    @Column(name = "deal_id", nullable = false)
    private UUID dealId;

    @Column(nullable = false)
    private int sequence;

    @Column(nullable = false)
    private long amount;

    @Column(nullable = false)
    private String currency;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentState state;

    @Enumerated(EnumType.STRING)
    @Column(name = "due_trigger", nullable = false)
    private PaymentTrigger trigger;

    private String reference;

    @Column(name = "receipt_file_id")
    private UUID receiptFileId;

    @Column(name = "marked_paid_at")
    private Instant markedPaidAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    protected Payment() {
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
}
