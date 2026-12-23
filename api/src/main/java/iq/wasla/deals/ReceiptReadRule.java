package iq.wasla.deals;

import java.util.UUID;

import iq.wasla.files.FilePurpose;
import iq.wasla.files.FileReadRule;
import iq.wasla.files.StoredFile;
import iq.wasla.payments.PaymentRepository;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** FR-03: both parties of a deal read the receipt one of its payments holds now. */
@Component
class ReceiptReadRule implements FileReadRule {

    private final PaymentRepository payments;
    private final DealRepository deals;
    private final DealParties parties;
    private final TransactionTemplate tx;

    ReceiptReadRule(PaymentRepository payments, DealRepository deals, DealParties parties, TransactionTemplate tx) {
        this.payments = payments;
        this.deals = deals;
        this.parties = parties;
        this.tx = tx;
    }

    @Override
    public boolean mayRead(StoredFile file, UUID userId) {
        if (file.getPurpose() != FilePurpose.PAYMENT_RECEIPT) {
            return false;
        }
        return Boolean.TRUE.equals(tx.execute(s -> payments.findByReceiptFileId(file.getId()).stream()
                .anyMatch(payment -> deals.findById(payment.getDealId())
                        .flatMap(deal -> parties.of(deal, userId))
                        .isPresent())));
    }
}
