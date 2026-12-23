package iq.wasla.payments;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

// Transactional so a call from outside a transaction still runs with the caller's RLS context.
@Transactional(readOnly = true)
public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    List<Payment> findByDealIdInOrderByDealIdAscSequenceAsc(Collection<UUID> dealIds);

    @Query("select p.dealId from Payment p where p.id = :id")
    Optional<UUID> findDealIdById(UUID id);

    List<Payment> findByReceiptFileId(UUID receiptFileId);

    @Query("select p.id from Payment p where p.state = iq.wasla.payments.PaymentState.MARKED_PAID"
            + " and p.markedPaidAt < :before order by p.markedPaidAt, p.id")
    List<UUID> findMarkedPaidBefore(Instant before);
}
