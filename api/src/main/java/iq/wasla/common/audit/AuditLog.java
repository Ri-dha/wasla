package iq.wasla.common.audit;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import iq.wasla.common.persistence.BaseEntity;

import org.hibernate.annotations.Immutable;

/**
 * One row of the audit trail: who changed what, from which state to which, when
 * ({@code created_at}). Rows are append-only: the API's database role has no UPDATE or DELETE
 * grant on {@code audit_log}, and only admins can read it (V001).
 */
@Entity
@Immutable
@Table(name = "audit_log")
public class AuditLog extends BaseEntity {

    /** The signed-in user who made the change; null when the system did it (a scheduled job, sign-up). */
    @Column(name = "actor_id", updatable = false)
    private UUID actorId;

    @Column(name = "entity_type", nullable = false, updatable = false)
    private String entityType;

    @Column(name = "entity_id", nullable = false, updatable = false)
    private UUID entityId;

    @Column(nullable = false, updatable = false)
    private String action;

    @Column(name = "from_state", updatable = false)
    private String fromState;

    @Column(name = "to_state", updatable = false)
    private String toState;

    protected AuditLog() {
    }

    AuditLog(UUID actorId, String entityType, UUID entityId, String action, String fromState, String toState) {
        this.actorId = actorId;
        this.entityType = entityType;
        this.entityId = entityId;
        this.action = action;
        this.fromState = fromState;
        this.toState = toState;
    }

    public UUID getActorId() {
        return actorId;
    }

    public String getEntityType() {
        return entityType;
    }

    public UUID getEntityId() {
        return entityId;
    }

    public String getAction() {
        return action;
    }

    public String getFromState() {
        return fromState;
    }

    public String getToState() {
        return toState;
    }
}
