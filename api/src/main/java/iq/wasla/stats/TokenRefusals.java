package iq.wasla.stats;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.rls.RlsContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** FR-29: a platform refused an account's token, on any read: the account is disconnected at once and its creator told. */
@Component
class TokenRefusals {

    private static final Logger log = LoggerFactory.getLogger(TokenRefusals.class);

    private final SocialAccountStore store;
    private final StatsDerived derived;
    private final AuditLogService audit;
    private final TransactionTemplate tx;

    TokenRefusals(SocialAccountStore store, StatsDerived derived, AuditLogService audit, TransactionTemplate tx) {
        this.store = store;
        this.derived = derived;
        this.audit = audit;
        this.tx = tx;
    }

    void disconnect(UUID accountId, UUID profileId, Instant now, LocalDate today) {
        RlsContext.asSystem(tx, () -> {
            if (store.markDisconnected(accountId, now)) {
                audit.recordAsSystem("social_account", accountId, "disconnected_by_platform", "CONNECTED", "DISCONNECTED");
                derived.refresh(profileId, today);
            }
        });
        log.info("Account {} disconnected: the platform refused its token", accountId);
    }
}
