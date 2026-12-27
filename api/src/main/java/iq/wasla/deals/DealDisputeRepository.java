package iq.wasla.deals;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

// Transactional so a call from outside a transaction still runs with the caller's RLS context.
@Transactional(readOnly = true)
public interface DealDisputeRepository extends JpaRepository<DealDispute, UUID> {

    /** The open dispute of each deal, or the one raised last if none is open. */
    @Query("""
            select x from DealDispute x where x.dealId in :dealIds
              and x.raisedAt = (select max(y.raisedAt) from DealDispute y where y.dealId = x.dealId)
            """)
    List<DealDispute> findNewestOf(Collection<UUID> dealIds);

    List<DealDispute> findByDealIdOrderByRaisedAtAsc(UUID dealId);
}
