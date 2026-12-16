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

    public void changePassword(String newPasswordHash) {
        passwordHash = newPasswordHash;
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
