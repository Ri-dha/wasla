package iq.wasla.campaigns;

import java.time.LocalDate;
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
public interface CampaignRepository extends JpaRepository<Campaign, UUID> {

    List<Campaign> findByBrandProfileIdOrderByCreatedAtDescIdDesc(UUID brandProfileId);

    @Transactional
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Campaign c where c.id = :id")
    Optional<Campaign> findByIdForUpdate(UUID id);

    @Transactional
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Campaign c where c.state = iq.wasla.campaigns.CampaignState.OPEN"
            + " and c.applicationDeadline < :day order by c.applicationDeadline, c.id")
    List<Campaign> findOpenWithDeadlineBefore(LocalDate day);
}
