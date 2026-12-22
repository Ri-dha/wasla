package iq.wasla.payments;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

// Transactional so a call from outside a transaction still runs with the caller's RLS context.
@Transactional(readOnly = true)
public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    List<Payment> findByDealIdInOrderByDealIdAscSequenceAsc(Collection<UUID> dealIds);
}
