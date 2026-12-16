package iq.wasla.accounts;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import iq.wasla.common.audit.AuditLogService;
import iq.wasla.common.ratelimit.RateLimiter;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.common.web.ApiException;
import iq.wasla.files.FilePurpose;
import iq.wasla.files.FileService;
import iq.wasla.files.StoredFile;
import iq.wasla.files.StoredFileRepository;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/** The document an account is reviewed on: a trade licence for a brand, an ID for a creator (FR-02). */
@Service
public class AccountDocumentService {

    private final AccountDocumentRepository documents;
    private final UserRepository users;
    private final StoredFileRepository storedFiles;
    private final FileService files;
    private final AuditLogService audit;
    private final RateLimiter rateLimiter;
    private final TransactionTemplate tx;

    AccountDocumentService(AccountDocumentRepository documents, UserRepository users, StoredFileRepository storedFiles,
            FileService files, AuditLogService audit, RateLimiter rateLimiter, TransactionTemplate tx) {
        this.documents = documents;
        this.users = users;
        this.storedFiles = storedFiles;
        this.files = files;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
        this.tx = tx;
    }

    record Attached(AccountDocument document, StoredFile file) {
    }

    /**
     * Must run inside the caller's system transaction: the file's object is removed again if that
     * transaction does not commit (see FileService.store), so a failed sign-up leaves nothing behind.
     */
    Attached attach(User user, MultipartFile upload) {
        StoredFile file = files.store(user.getId(), FilePurpose.ACCOUNT_DOCUMENT, upload);
        AccountDocument document = documents.saveAndFlush(
                new AccountDocument(user.getId(), DocumentKind.forRole(user.getRole()), file.getId()));
        audit.record("account_document", document.getId(), "submitted", null, document.getDecision().name());
        return new Attached(document, file);
    }

    public Optional<DocumentView> latest(UUID userId) {
        return tx.execute(s -> documents.findFirstByUserIdOrderByCreatedAtDescIdDesc(userId)
                .flatMap(d -> storedFiles.findById(d.getFileId()).map(f -> DocumentView.forOwner(d, f))));
    }

    /** A new document after a rejection, or the first one of an account older than the review. */
    public DocumentView replace(UUID userId, MultipartFile upload) {
        rateLimiter.check("document:user:" + userId, 10, Duration.ofHours(1));
        requirePresent(upload);
        try {
            // The caller is known; system because users may not insert documents or touch review_status.
            return RlsContext.asSystem(tx, () -> {
                User user = users.findByIdForUpdate(userId).orElseThrow(
                        () -> new ApiException(HttpStatus.UNAUTHORIZED, "invalid_session", "Please sign in again"));
                if (user.getRole() == UserRole.ADMIN) {
                    throw new ApiException(HttpStatus.FORBIDDEN, "not_allowed", "Admins are not reviewed");
                }
                AccountDocument latest = documents.findFirstByUserIdOrderByCreatedAtDescIdDesc(userId).orElse(null);
                if (latest != null && latest.getDecision() != DocumentDecision.REJECTED) {
                    throw alreadySubmitted();
                }
                Attached attached = attach(user, upload);
                ReviewStatus before = user.getReviewStatus();
                if (before != ReviewStatus.PENDING) {
                    user.review(ReviewStatus.PENDING);
                    audit.record("user", userId, "review_status_changed", before.name(), ReviewStatus.PENDING.name());
                }
                return DocumentView.forOwner(attached.document(), attached.file());
            });
        } catch (DataIntegrityViolationException e) {
            throw alreadySubmitted();
        }
    }

    static void requirePresent(MultipartFile upload) {
        if (upload == null || upload.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "document_required",
                    "Attach your trade licence or ID as a PDF, JPEG or PNG file");
        }
    }

    private static ApiException alreadySubmitted() {
        return new ApiException(HttpStatus.CONFLICT, "document_already_submitted",
                "Your document is already with us; a new one can be sent only after a rejection");
    }
}
