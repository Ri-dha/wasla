package iq.wasla.profiles;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

// Transactional so a call from outside a transaction still runs with the caller's RLS context.
@Transactional(readOnly = true)
public interface CreatorProfileRepository extends JpaRepository<CreatorProfile, UUID> {

    Optional<CreatorProfile> findByUserId(UUID userId);

    Optional<CreatorProfile> findByPublicHandle(String publicHandle);
}
