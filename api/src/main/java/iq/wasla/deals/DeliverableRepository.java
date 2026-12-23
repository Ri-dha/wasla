package iq.wasla.deals;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

// Transactional so a call from outside a transaction still runs with the caller's RLS context.
@Transactional(readOnly = true)
public interface DeliverableRepository extends JpaRepository<Deliverable, UUID> {

    List<Deliverable> findByDealIdInOrderByDealIdAscPositionAsc(Collection<UUID> dealIds);

    @Query("select d.dealId from Deliverable d where d.id = :id")
    Optional<UUID> findDealIdById(UUID id);

    Optional<Deliverable> findByScreenshotFileId(UUID screenshotFileId);
}
