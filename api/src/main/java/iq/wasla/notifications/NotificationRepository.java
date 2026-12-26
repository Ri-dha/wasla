package iq.wasla.notifications;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

// Transactional so a call from outside a transaction still runs with the caller's RLS context.
@Transactional(readOnly = true)
interface NotificationRepository extends JpaRepository<Notification, UUID> {

    Page<Notification> findByUserIdOrderByEventAtDescIdDesc(UUID userId, Pageable pageable);

    long countByUserIdAndReadAtIsNull(UUID userId);

    boolean existsByIdAndUserId(UUID id, UUID userId);

    @Transactional
    @Modifying
    @Query(value = "update notifications set read_at = :at, updated_at = :at where id = :id and user_id = :userId and read_at is null",
            nativeQuery = true)
    int markRead(UUID id, UUID userId, Instant at);

    @Transactional
    @Modifying
    @Query(value = "update notifications set read_at = :at, updated_at = :at where user_id = :userId and read_at is null",
            nativeQuery = true)
    int markAllRead(UUID userId, Instant at);
}
