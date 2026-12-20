package iq.wasla.campaigns;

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
public interface ApplicationRepository extends JpaRepository<Application, UUID> {

    Optional<Application> findByCampaignIdAndCreatorProfileId(UUID campaignId, UUID creatorProfileId);

    List<Application> findByCreatorProfileIdAndCampaignIdIn(UUID creatorProfileId, Collection<UUID> campaignIds);

    List<Application> findByCreatorProfileIdOrderByAppliedAtDescIdDesc(UUID creatorProfileId);

    @Transactional
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Application a where a.campaignId = :campaignId and a.creatorProfileId = :creatorProfileId")
    Optional<Application> findOnCampaignForUpdate(UUID campaignId, UUID creatorProfileId);

    @Transactional
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Application a where a.id = :id and a.creatorProfileId = :creatorProfileId")
    Optional<Application> findOwnForUpdate(UUID id, UUID creatorProfileId);

    @Transactional
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Application a where a.id = :id")
    Optional<Application> findByIdForUpdate(UUID id);
}
