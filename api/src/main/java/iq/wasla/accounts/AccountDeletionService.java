package iq.wasla.accounts;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import iq.wasla.accounts.AuthDtos.DeletePreview;
import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.ratelimit.RateLimiter;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.common.security.RevokedAccounts;
import iq.wasla.common.security.WaslaSecurityProperties;
import iq.wasla.common.storage.ObjectStorage;
import iq.wasla.common.storage.StorageException;
import iq.wasla.common.web.ApiException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * THE-38 N-11, PRD Privacy, NFR-06: a user deletes their own account. The row stays, because the
 * other side's deals and payments hang off it; {@code app.empty_account} (V032) closes what is
 * open, keeps the name on the deals and removes the rest, in one system transaction.
 */
@Service
class AccountDeletionService implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AccountDeletionService.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Long>> COUNTS = new TypeReference<>() {
    };

    private final UserRepository users;
    private final AccountSettingsService settings;
    private final AccountMailer mailer;
    private final AuditLogService audit;
    private final RevokedAccounts revoked;
    private final ObjectStorage storage;
    private final RateLimiter rateLimiter;
    private final JdbcTemplate jdbc;
    private final EntityManager em;
    private final TransactionTemplate tx;
    private final WaslaSecurityProperties properties;

    AccountDeletionService(UserRepository users, AccountSettingsService settings, AccountMailer mailer,
            AuditLogService audit, RevokedAccounts revoked, ObjectStorage storage, RateLimiter rateLimiter,
            JdbcTemplate jdbc, EntityManager em, TransactionTemplate tx, WaslaSecurityProperties properties) {
        this.users = users;
        this.settings = settings;
        this.mailer = mailer;
        this.audit = audit;
        this.revoked = revoked;
        this.storage = storage;
        this.rateLimiter = rateLimiter;
        this.jdbc = jdbc;
        this.em = em;
        this.tx = tx;
        this.properties = properties;
    }

    DeletePreview preview(UUID userId) {
        return tx.execute(s -> closures(userId));
    }

    void delete(UUID userId, String password) {
        rateLimiter.check("delete:user:" + userId, 10, Duration.ofMinutes(15));
        record Gone(String email, String name, UiLocale locale, List<String> objectKeys) {
        }
        Gone gone;
        try {
            gone = RlsContext.asSystem(tx, () -> {
                User user = users.findByIdForUpdate(userId).orElseThrow(AccountSettingsService::invalidSession);
                if (user.getRole() == UserRole.ADMIN) {
                    throw new ApiException(HttpStatus.FORBIDDEN, "not_allowed", "An admin account cannot be deleted here");
                }
                if (user.getStatus() != UserStatus.ACTIVE) {
                    throw new ApiException(HttpStatus.FORBIDDEN, "account_suspended", "This account is suspended");
                }
                settings.requirePassword(user, password);
                if (closures(userId).activeDeals() > 0) {
                    throw activeDeals();
                }
                Gone before = new Gone(user.getEmail(), user.getDisplayName(), user.getLocale(), List.of());
                audit.record("user", userId, "account_deleted", UserStatus.ACTIVE.name(), UserStatus.DELETED.name());
                List<String> keys = jdbc.queryForList("select unnest(app.empty_account(?))", String.class, userId);
                // The function changed rows behind the persistence context.
                em.clear();
                return new Gone(before.email(), before.name(), before.locale(), keys);
            });
        } catch (DataAccessException e) {
            // An acceptance committed between the check and the closures: the function refused.
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("deal in progress")) {
                throw activeDeals();
            }
            throw e;
        }
        revoked.revoke(userId);
        for (String key : gone.objectKeys()) {
            try {
                storage.delete(key);
            } catch (StorageException e) {
                log.error("Orphaned object {}: its account was deleted and it could not be removed", key, e);
            }
        }
        mailer.sendAccountDeleted(gone.email(), gone.name(), gone.locale(),
                properties.webBaseUrl() + "/" + gone.locale().name());
    }

    /** Access tokens of accounts deleted shortly before a restart stay refused after it. */
    @Override
    public void run(ApplicationArguments args) {
        List<UUID> recent = RlsContext.asSystem(tx, () -> jdbc.queryForList(
                "select id from users where status = 'DELETED' and deleted_at > now() - make_interval(secs => ?)",
                UUID.class, (double) properties.accessTokenTtl().toSeconds()));
        recent.forEach(revoked::revoke);
    }

    private DeletePreview closures(UUID userId) {
        String json = jdbc.queryForObject("select app.account_closures(?)::text", String.class, userId);
        Map<String, Long> counts = json == null ? Map.of() : JSON.readValue(json, COUNTS);
        return new DeletePreview(count(counts, "activeDeals"), count(counts, "openCampaigns"),
                count(counts, "draftCampaigns"), count(counts, "applicantsToReject"),
                count(counts, "invitationsToWithdraw"), count(counts, "applicationsToWithdraw"),
                count(counts, "invitationsToDecline"));
    }

    private static long count(Map<String, Long> counts, String name) {
        return counts.getOrDefault(name, 0L);
    }

    private static ApiException activeDeals() {
        return new ApiException(HttpStatus.CONFLICT, "active_deals",
                "Complete or cancel your deals in progress before deleting the account");
    }
}
