package iq.wasla.accounts;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import iq.wasla.common.persistence.BaseEntity;

@Entity
@Table(name = "users")
public class User extends BaseEntity {

    @Column(nullable = false)
    private String email;

    @Column(name = "password_hash")
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserStatus status = UserStatus.ACTIVE;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UiLocale locale = UiLocale.ar;

    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_status", nullable = false)
    private ReviewStatus reviewStatus;

    @Column(name = "password_changed_at", nullable = false)
    private Instant passwordChangedAt = Instant.now();

    @Column(name = "deleted_at", insertable = false, updatable = false)
    private Instant deletedAt;

    @Column(name = "pending_email")
    private String pendingEmail;

    @Column(name = "pending_email_token_hash")
    private String pendingEmailTokenHash;

    @Column(name = "pending_email_expires_at")
    private Instant pendingEmailExpiresAt;

    protected User() {
    }

    public User(String email, String passwordHash, UserRole role, String displayName, UiLocale locale) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = role;
        this.displayName = displayName;
        this.locale = locale;
        // Admins are never reviewed (users_admin_approved, V005).
        this.reviewStatus = role == UserRole.ADMIN ? ReviewStatus.APPROVED : ReviewStatus.PENDING;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public UserRole getRole() {
        return role;
    }

    public UserStatus getStatus() {
        return status;
    }

    public String getDisplayName() {
        return displayName;
    }

    public UiLocale getLocale() {
        return locale;
    }

    public Instant getEmailVerifiedAt() {
        return emailVerifiedAt;
    }

    public ReviewStatus getReviewStatus() {
        return reviewStatus;
    }

    public boolean isEmailVerified() {
        return emailVerifiedAt != null;
    }

    public void markEmailVerified(Instant when) {
        if (emailVerifiedAt == null) {
            emailVerifiedAt = when;
        }
    }

    public void changePassword(String newPasswordHash, Instant when) {
        passwordHash = newPasswordHash;
        passwordChangedAt = when;
    }

    public Instant getPasswordChangedAt() {
        return passwordChangedAt;
    }

    public void setLocale(UiLocale locale) {
        this.locale = locale;
    }

    /** The address waiting for its link to be used, or null. */
    public String getPendingEmail() {
        return pendingEmail;
    }

    public boolean hasUsablePendingEmail(Instant now) {
        return pendingEmail != null && pendingEmailExpiresAt.isAfter(now);
    }

    public void requestEmailChange(String newEmail, String tokenHash, Instant expiresAt) {
        pendingEmail = newEmail;
        pendingEmailTokenHash = tokenHash;
        pendingEmailExpiresAt = expiresAt;
    }

    /** The pending address becomes the account's, verified: its owner just used the link sent to it. */
    public void confirmEmailChange(Instant when) {
        email = pendingEmail;
        emailVerifiedAt = when;
        clearPendingEmail();
    }

    public void clearPendingEmail() {
        pendingEmail = null;
        pendingEmailTokenHash = null;
        pendingEmailExpiresAt = null;
    }

    public void suspend() {
        status = UserStatus.SUSPENDED;
    }

    public void liftSuspension() {
        status = UserStatus.ACTIVE;
    }

    public void review(ReviewStatus newStatus) {
        reviewStatus = newStatus;
    }
}
