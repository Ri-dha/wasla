package iq.wasla.admin;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;

import iq.wasla.accounts.AccountDocument;
import iq.wasla.accounts.AccountDocumentRepository;
import iq.wasla.accounts.AccountMailer;
import iq.wasla.accounts.DocumentDecision;
import iq.wasla.accounts.DocumentView;
import iq.wasla.accounts.RefreshTokenRepository;
import iq.wasla.accounts.ReviewStatus;
import iq.wasla.accounts.User;
import iq.wasla.accounts.UserRepository;
import iq.wasla.accounts.UserRole;
import iq.wasla.accounts.UserStatus;
import iq.wasla.admin.AdminDtos.AdminUserRow;
import iq.wasla.admin.AdminDtos.AdminUserView;
import iq.wasla.admin.AdminDtos.UserPage;
import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.security.WaslaSecurityProperties;
import iq.wasla.common.web.ApiException;
import iq.wasla.files.StoredFile;
import iq.wasla.files.StoredFileRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FR-04: the admin's users page and account review. Reads and decisions run as the signed-in
 * admin under row-level security; only suspending runs as system, because refresh tokens are
 * system-only rows.
 */
@Service
class AdminUsersService {

    static final int DEFAULT_PAGE_SIZE = 6;
    static final int MAX_PAGE_SIZE = 100;
    static final int MAX_NOTE_LENGTH = 1_000;

    enum StatusFilter {
        ACTIVE, SUSPENDED, NEEDS_REVIEW
    }

    // At most one document of a user is pending (account_documents_one_pending_key), so the join adds no rows.
    private static final String FROM = " from User u left join AccountDocument d"
            + " on d.userId = u.id and d.decision = :pending where 1 = 1";

    private final UserRepository users;
    private final AccountDocumentRepository documents;
    private final StoredFileRepository files;
    private final RefreshTokenRepository refreshTokens;
    private final AuditLogService audit;
    private final AccountMailer mailer;
    private final EntityManager em;
    private final TransactionTemplate tx;
    private final WaslaSecurityProperties properties;
    private final Clock clock;

    AdminUsersService(UserRepository users, AccountDocumentRepository documents, StoredFileRepository files,
            RefreshTokenRepository refreshTokens, AuditLogService audit, AccountMailer mailer, EntityManager em,
            TransactionTemplate tx, WaslaSecurityProperties properties, Clock clock) {
        this.users = users;
        this.documents = documents;
        this.files = files;
        this.refreshTokens = refreshTokens;
        this.audit = audit;
        this.mailer = mailer;
        this.em = em;
        this.tx = tx;
        this.properties = properties;
        this.clock = clock;
    }

    UserPage list(String text, UserRole role, StatusFilter status, int page, int pageSize) {
        int size = pageSize < 1 ? DEFAULT_PAGE_SIZE : Math.min(pageSize, MAX_PAGE_SIZE);
        int number = Math.max(page, 1);

        Map<String, Object> params = new HashMap<>();
        params.put("pending", DocumentDecision.PENDING);
        StringBuilder where = new StringBuilder();
        if (text != null && !text.isBlank()) {
            where.append(" and (lower(u.displayName) like :text escape '!' or lower(u.email) like :text escape '!')");
            params.put("text", "%" + escapeLike(text.strip().toLowerCase(Locale.ROOT)) + "%");
        }
        if (role != null) {
            where.append(" and u.role = :role");
            params.put("role", role);
        }
        if (status == StatusFilter.NEEDS_REVIEW) {
            where.append(" and d.id is not null");
        } else if (status != null) {
            where.append(" and u.status = :status");
            params.put("status", status == StatusFilter.ACTIVE ? UserStatus.ACTIVE : UserStatus.SUSPENDED);
        }

        return tx.execute(s -> {
            TypedQuery<Long> count = em.createQuery("select count(u)" + FROM + where, Long.class);
            TypedQuery<User> select = em.createQuery("select u" + FROM + where
                    + " order by case when d.id is null then 1 else 0 end, u.createdAt desc, u.id desc", User.class);
            params.forEach((name, value) -> {
                count.setParameter(name, value);
                select.setParameter(name, value);
            });
            long total = count.getSingleResult();
            List<User> found = select.setFirstResult((number - 1) * size).setMaxResults(size).getResultList();
            return new UserPage(rows(found), number, size, total, (int) ((total + size - 1) / size));
        });
    }

    AdminUserRow get(UUID id) {
        return tx.execute(s -> row(users.findById(id).orElseThrow(AdminUsersService::userNotFound)));
    }

    AdminUserRow approve(UUID id) {
        Decided decided = decide(id, DocumentDecision.APPROVED, null);
        mailer.sendDocumentApproved(decided.user(), webLink(decided.user(), "dashboard"));
        return decided.row();
    }

    AdminUserRow reject(UUID id, String rawNote) {
        if (rawNote == null || rawNote.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "note_required", "Say why the document is rejected");
        }
        String note = rawNote.strip();
        if (note.length() > MAX_NOTE_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "note_too_long", "The note is longer than 1,000 characters");
        }
        Decided decided = decide(id, DocumentDecision.REJECTED, note);
        mailer.sendDocumentRejected(decided.user(), note, webLink(decided.user(), "profile"));
        return decided.row();
    }

    AdminUserRow suspend(UUID id) {
        if (id.equals(CurrentUser.id())) {
            throw notAllowed();
        }
        return RlsContext.asSystem(tx, () -> {
            User user = users.findByIdForUpdate(id).orElseThrow(AdminUsersService::userNotFound);
            if (user.getRole() == UserRole.ADMIN) {
                throw notAllowed();
            }
            if (user.getStatus() == UserStatus.DELETED) {
                throw new ApiException(HttpStatus.CONFLICT, "invalid_state", "This account was deleted");
            }
            if (user.getStatus() != UserStatus.SUSPENDED) {
                user.suspend();
                audit.record("user", id, "suspended", UserStatus.ACTIVE.name(), UserStatus.SUSPENDED.name());
                refreshTokens.revokeAllForUser(id, clock.instant());
            }
            return row(user);
        });
    }

    AdminUserRow liftSuspension(UUID id) {
        return tx.execute(s -> {
            User user = users.findByIdForUpdate(id).orElseThrow(AdminUsersService::userNotFound);
            if (user.getStatus() == UserStatus.SUSPENDED) {
                user.liftSuspension();
                audit.record("user", id, "suspension_lifted", UserStatus.SUSPENDED.name(), UserStatus.ACTIVE.name());
            }
            return row(user);
        });
    }

    private record Decided(AdminUserRow row, User user) {
    }

    // The email is sent by the caller, after this transaction has committed.
    private Decided decide(UUID id, DocumentDecision decision, String note) {
        ReviewStatus review = decision == DocumentDecision.APPROVED ? ReviewStatus.APPROVED : ReviewStatus.REJECTED;
        return tx.execute(s -> {
            User user = users.findByIdForUpdate(id).orElseThrow(AdminUsersService::userNotFound);
            AccountDocument document = documents.findFirstByUserIdOrderByCreatedAtDescIdDesc(id)
                    .filter(d -> d.getDecision() == DocumentDecision.PENDING)
                    .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "invalid_state",
                            "This account has no document waiting for review"));
            ReviewStatus before = user.getReviewStatus();
            document.decide(decision, note, CurrentUser.id(), clock.instant());
            user.review(review);
            audit.record("account_document", document.getId(), decision.name().toLowerCase(Locale.ROOT),
                    DocumentDecision.PENDING.name(), decision.name());
            audit.record("user", id, "review_status_changed", before.name(), review.name());
            return new Decided(row(user), user);
        });
    }

    private AdminUserRow row(User user) {
        return rows(List.of(user)).getFirst();
    }

    private List<AdminUserRow> rows(List<User> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, AccountDocument> latest = new HashMap<>();
        for (AccountDocument document : documents.findByUserIdInOrderByCreatedAtDescIdDesc(
                found.stream().map(User::getId).toList())) {
            latest.putIfAbsent(document.getUserId(), document);
        }
        Map<UUID, StoredFile> stored = files.findAllById(latest.values().stream().map(AccountDocument::getFileId).toList())
                .stream().collect(Collectors.toMap(StoredFile::getId, Function.identity()));

        List<AdminUserRow> rows = new ArrayList<>();
        for (User user : found) {
            AccountDocument document = latest.get(user.getId());
            StoredFile file = document == null ? null : stored.get(document.getFileId());
            rows.add(new AdminUserRow(AdminUserView.of(user), user.getDisplayName(), null,
                    file == null ? null : DocumentView.forAdmin(document, file), null));
        }
        return rows;
    }

    private String webLink(User user, String page) {
        return properties.webBaseUrl() + "/" + user.getLocale().name() + "/" + page;
    }

    private static String escapeLike(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private static ApiException userNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "user_not_found", "User not found");
    }

    private static ApiException notAllowed() {
        return new ApiException(HttpStatus.FORBIDDEN, "not_allowed", "An admin account cannot be suspended");
    }
}
