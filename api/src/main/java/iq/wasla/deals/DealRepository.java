package iq.wasla.deals;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

// Transactional so a call from outside a transaction still runs with the caller's RLS context.
@Transactional(readOnly = true)
public interface DealRepository extends JpaRepository<Deal, UUID> {

    List<Deal> findAllByOrderByCreatedAtDescIdDesc();

    Optional<Deal> findByApplicationId(UUID applicationId);

    long countByCampaignId(UUID campaignId);

    long countByCampaignIdAndStateNotIn(UUID campaignId, Collection<DealState> states);

    /** FR-22: active deals with every deliverable approved and every payment confirmed, which should be completed. */
    @Query("""
            select d.id from Deal d where d.state = iq.wasla.deals.DealState.ACTIVE
              and exists (select 1 from Deliverable x where x.dealId = d.id)
              and not exists (select 1 from Deliverable x where x.dealId = d.id and x.state <> iq.wasla.deals.DeliverableState.APPROVED)
              and exists (select 1 from Payment p where p.dealId = d.id)
              and not exists (select 1 from Payment p where p.dealId = d.id and p.state <> iq.wasla.payments.PaymentState.CONFIRMED)
            """)
    List<UUID> findReadyToComplete();

    @Transactional
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Deal d where d.id = :id")
    Optional<Deal> findByIdForUpdate(UUID id);
}
