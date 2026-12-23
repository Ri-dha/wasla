package iq.wasla.common.audit;

import java.util.UUID;

import iq.wasla.common.security.CurrentUser;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the audit trail. SRS: "Every state change on deals, deliverables and payments writes
 * an audit row: who, from, to, when."
 */
@Service
public class AuditLogService {

    private final AuditLogRepository auditLog;

    AuditLogService(AuditLogRepository auditLog) {
        this.auditLog = auditLog;
    }

    /**
     * Records one state change inside the caller's transaction, so the audit row commits or
     * rolls back together with the change it describes. Calling it outside a transaction is a
     * bug and fails ({@link Propagation#MANDATORY}).
     *
     * <p>"Who" is the signed-in user, or null when nobody is signed in, which the database
     * accepts only inside {@code RlsContext.asSystem(...)}: the insert policy is
     * {@code app.is_system() or actor_id = app.current_user_id()}. The row is flushed at once
     * so a refused insert fails here, not at commit.
     *
     * @param entityType what changed, e.g. {@code "deal"}
     * @param entityId   the id of the row that changed
     * @param action     what happened, e.g. {@code "status_changed"}
     * @param fromState  the state before, or null when the entity was created
     * @param toState    the state after, or null when it has none
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public AuditLog record(String entityType, UUID entityId, String action, String fromState, String toState) {
        UUID actorId = CurrentUser.find().orElse(null);
        return auditLog.saveAndFlush(new AuditLog(actorId, entityType, entityId, action, fromState, toState));
    }

    /**
     * As {@link #record}, for a change the system makes on its own account while a user's request
     * is being served: nobody is the actor. The database accepts it only in a system transaction.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public AuditLog recordAsSystem(String entityType, UUID entityId, String action, String fromState, String toState) {
        return auditLog.saveAndFlush(new AuditLog(null, entityType, entityId, action, fromState, toState));
    }
}
