package iq.wasla.common.audit;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads return rows only to an admin or system code (row-level security, V001).
 *
 * <p>{@code @Transactional} matters here: the row-level security context is set when a
 * transaction begins, and query methods declared on a repository interface do not open one on
 * their own (only the inherited CRUD methods do). Without it a call from outside a transaction
 * would run with no user and see no rows.
 */
@Transactional(readOnly = true)
public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {

    List<AuditLog> findByEntityTypeAndEntityIdOrderByCreatedAtAsc(String entityType, UUID entityId);
}
