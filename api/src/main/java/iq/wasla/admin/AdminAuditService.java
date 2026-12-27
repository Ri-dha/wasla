package iq.wasla.admin;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import iq.wasla.admin.AdminDtos.AuditRowView;
import iq.wasla.common.web.ApiException;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * PRD AD2, FR-03: the history of one deal, campaign or user: who, from, to, when. Read as the
 * signed-in admin: row-level security shows the audit log to admins only. A deal's history takes in
 * its terms, deliverables and payments; a user's, the decisions on their documents.
 */
@Service
class AdminAuditService {

    private static final String ROWS = """
            select a.id, a.entity_type, a.entity_id, a.action, a.from_state, a.to_state, a.actor_id,
                   u.display_name as actor_name, u.role as actor_role, a.created_at
            from audit_log a left join users u on u.id = a.actor_id
            where %s
            order by a.created_at, a.id
            """;

    private static final String DEAL = """
            (a.entity_type = 'deal' and a.entity_id = ?)
            or (a.entity_type = 'contract_terms' and a.entity_id in (select t.id from contract_terms t where t.deal_id = ?))
            or (a.entity_type = 'deliverable' and a.entity_id in (select x.id from deliverables x where x.deal_id = ?))
            or (a.entity_type = 'payment' and a.entity_id in (select p.id from payments p where p.deal_id = ?))
            """;

    private static final String CAMPAIGN = "a.entity_type = 'campaign' and a.entity_id = ?";

    private static final String USER = """
            (a.entity_type = 'user' and a.entity_id = ?)
            or (a.entity_type = 'account_document' and a.entity_id in (select d.id from account_documents d where d.user_id = ?))
            """;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    AdminAuditService(JdbcTemplate jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
    }

    /** Oldest first. An entity nobody has changed, or that does not exist, has no rows. */
    List<AuditRowView> history(String entityType, String entityId) {
        String type = entityType == null ? "" : entityType.strip().toLowerCase(Locale.ROOT);
        String where = switch (type) {
            case "deal" -> DEAL;
            case "campaign" -> CAMPAIGN;
            case "user" -> USER;
            default -> throw ApiException.invalidField("entityType", "Choose deal, campaign or user");
        };
        UUID id;
        try {
            id = UUID.fromString(entityId == null ? "" : entityId.strip());
        } catch (IllegalArgumentException e) {
            throw ApiException.invalidField("entityId", "This is not an id");
        }
        Object[] args = new Object[(int) where.chars().filter(c -> c == '?').count()];
        java.util.Arrays.fill(args, id);
        return tx.execute(s -> jdbc.query(ROWS.formatted(where), (row, n) -> {
            UUID actor = row.getObject("actor_id", UUID.class);
            String role = row.getString("actor_role");
            return new AuditRowView(row.getObject("id", UUID.class), row.getString("entity_type"),
                    row.getObject("entity_id", UUID.class), row.getString("action"), row.getString("from_state"),
                    row.getString("to_state"), actor, actor == null ? AuditRowView.SYSTEM : row.getString("actor_name"),
                    role == null ? null : role.toLowerCase(Locale.ROOT), row.getTimestamp("created_at").toInstant());
        }, args));
    }
}
