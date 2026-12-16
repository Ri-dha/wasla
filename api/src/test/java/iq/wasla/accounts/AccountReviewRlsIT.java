package iq.wasla.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import iq.wasla.IntegrationTest;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.files.FilePurpose;
import iq.wasla.files.StoredFile;
import iq.wasla.files.StoredFileRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.support.TransactionTemplate;

/** NFR-03, FR-02, FR-03: row-level security on account_documents and the guard on users.review_status (V005). */
class AccountReviewRlsIT extends IntegrationTest {

    private static final String INSERT = "insert into account_documents (user_id, kind, file_id) values (?, 'TRADE_LICENCE', ?)";

    @Autowired
    UserRepository users;

    @Autowired
    AccountDocumentRepository documents;

    @Autowired
    StoredFileRepository files;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    User alice;
    User bob;
    User admin;
    AccountDocument alicesDocument;

    @BeforeEach
    void createUsersAndDocument() {
        alice = RlsContext.asSystem(tx, () -> users.save(newUser(UserRole.BRAND)));
        bob = RlsContext.asSystem(tx, () -> users.save(newUser(UserRole.CREATOR)));
        admin = RlsContext.asSystem(tx, () -> users.save(newUser(UserRole.ADMIN)));
        alicesDocument = RlsContext.asSystem(tx, () -> documents.save(
                new AccountDocument(alice.getId(), DocumentKind.TRADE_LICENCE, newFile(alice).getId())));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("FR-02: a new account starts in review, an admin is always approved")
    void newAccountsStartPendingAndAdminsApproved() {
        assertThat(alice.getReviewStatus()).isEqualTo(ReviewStatus.PENDING);
        assertThat(admin.getReviewStatus()).isEqualTo(ReviewStatus.APPROVED);

        String byDefault = RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "insert into users (email, role, display_name) values (?, 'CREATOR', 'x') returning review_status",
                String.class, "review-" + UUID.randomUUID() + "@example.com"));
        assertThat(byDefault).isEqualTo("PENDING");

        assertThatThrownBy(() -> RlsContext.asSystem(tx, () -> jdbc.update(
                "update users set review_status = 'PENDING' where id = ?", admin.getId())))
                .rootCause().hasMessageContaining("users_admin_approved");
    }

    @Test
    @DisplayName("NFR-03: the owner reads their document row")
    void ownerReadsTheirDocument() {
        signInAs(alice);

        assertThat(documents.findFirstByUserIdOrderByCreatedAtDescIdDesc(alice.getId())).isPresent();
    }

    @Test
    @DisplayName("NFR-03: another user and an anonymous request cannot read a document row")
    void anotherUserAndAnonymousCannotReadTheDocument() {
        assertThat(documents.findById(alicesDocument.getId())).isEmpty();

        signInAs(bob);

        assertThat(documents.findById(alicesDocument.getId())).isEmpty();
        assertThat(documents.findAll()).isEmpty();
    }

    @Test
    @DisplayName("NFR-03, FR-04: an admin reads every document row")
    void adminReadsAllDocuments() {
        signInAs(admin);

        assertThat(documents.findById(alicesDocument.getId())).isPresent();
    }

    @Test
    @DisplayName("NFR-03, FR-03: a user cannot set their own review status")
    void userCannotSetTheirOwnReviewStatus() {
        signInAs(alice);

        assertThatThrownBy(() -> tx.executeWithoutResult(s -> jdbc.update(
                "update users set review_status = 'APPROVED' where id = ?", alice.getId())))
                .rootCause().hasMessageContaining("only an admin or the system");

        assertThat(users.findById(alice.getId()).orElseThrow().getReviewStatus()).isEqualTo(ReviewStatus.PENDING);
    }

    @Test
    @DisplayName("NFR-03, FR-03: a user cannot decide, add or delete their own document")
    void userCannotDecideAddOrDeleteTheirOwnDocument() {
        UUID fileId = newFile(alice).getId();
        signInAs(alice);

        Integer decided = tx.execute(s -> jdbc.update(
                "update account_documents set decision = 'APPROVED' where id = ?", alicesDocument.getId()));
        assertThat(decided).isZero();

        assertThatThrownBy(() -> tx.executeWithoutResult(s -> jdbc.update(INSERT, alice.getId(), fileId)))
                .rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> jdbc.update(
                "delete from account_documents where id = ?", alicesDocument.getId())))
                .rootCause().hasMessageContaining("permission denied");

        assertThat(documents.findById(alicesDocument.getId()).orElseThrow().getDecision())
                .isEqualTo(DocumentDecision.PENDING);
    }

    @Test
    @DisplayName("FR-04: an admin decides a document and sets the review status, but cannot add a document")
    void adminDecidesButCannotAddADocument() {
        UUID fileId = newFile(bob).getId();
        signInAs(admin);

        Integer decided = tx.execute(s -> jdbc.update(
                "update account_documents set decision = 'APPROVED', decided_by = ?, decided_at = now() where id = ?",
                admin.getId(), alicesDocument.getId()));
        Integer reviewed = tx.execute(s -> jdbc.update(
                "update users set review_status = 'APPROVED' where id = ?", alice.getId()));
        assertThat(decided).isOne();
        assertThat(reviewed).isOne();

        assertThatThrownBy(() -> tx.executeWithoutResult(s -> jdbc.update(INSERT, bob.getId(), fileId)))
                .rootCause().hasMessageContaining("row-level security");
    }

    @Test
    @DisplayName("FR-02: a user has at most one document waiting, and earlier ones are kept")
    void atMostOnePendingDocumentAndHistoryIsKept() {
        UUID fileId = newFile(alice).getId();
        assertThatThrownBy(() -> RlsContext.asSystem(tx, () -> jdbc.update(INSERT, alice.getId(), fileId)))
                .rootCause().hasMessageContaining("account_documents_one_pending_key");

        RlsContext.asSystem(tx, () -> jdbc.update(
                "update account_documents set decision = 'REJECTED', note = 'Blurry' where id = ?", alicesDocument.getId()));
        RlsContext.asSystem(tx, () -> jdbc.update(INSERT, alice.getId(), fileId));

        signInAs(alice);
        assertThat(documents.findByUserIdOrderByCreatedAtDescIdDesc(alice.getId()))
                .extracting(AccountDocument::getDecision)
                .containsExactly(DocumentDecision.PENDING, DocumentDecision.REJECTED);
    }

    private StoredFile newFile(User owner) {
        return RlsContext.asSystem(tx, () -> files.save(new StoredFile(owner.getId(), FilePurpose.ACCOUNT_DOCUMENT,
                "account_document/2026/" + UUID.randomUUID(), "doc.pdf", "application/pdf", 10)));
    }

    private static User newUser(UserRole role) {
        return new User("review-" + UUID.randomUUID() + "@example.com", "{noop}x", role, "Review " + role, UiLocale.en);
    }

    private static void signInAs(User user) {
        Jwt jwt = Jwt.withTokenValue("test")
                .header("alg", "none")
                .subject(user.getId().toString())
                .claim("role", user.getRole().name())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }
}
