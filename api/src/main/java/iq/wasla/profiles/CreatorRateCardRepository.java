package iq.wasla.profiles;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

// Transactional so a call from outside a transaction still runs with the caller's RLS context.
@Transactional(readOnly = true)
public interface CreatorRateCardRepository extends JpaRepository<CreatorRateCard, UUID> {

    List<CreatorRateCard> findByCreatorProfileIdOrderByCreatedAtAscIdAsc(UUID creatorProfileId);

    List<CreatorRateCard> findByCreatorProfileIdIn(Collection<UUID> creatorProfileIds);

    Optional<CreatorRateCard> findByIdAndCreatorProfileId(UUID id, UUID creatorProfileId);

    boolean existsByCreatorProfileIdAndPlatformAndFormatAndIdNot(UUID creatorProfileId, Platform platform,
            DeliverableFormat format, UUID id);

    boolean existsByCreatorProfileIdAndPlatformAndFormat(UUID creatorProfileId, Platform platform, DeliverableFormat format);
}
