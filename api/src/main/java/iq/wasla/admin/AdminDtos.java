package iq.wasla.admin;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import iq.wasla.accounts.DocumentView;
import iq.wasla.accounts.ReviewStatus;
import iq.wasla.accounts.UiLocale;
import iq.wasla.accounts.User;
import iq.wasla.accounts.UserRole;
import iq.wasla.accounts.UserStatus;
import iq.wasla.files.FileView;

final class AdminDtos {

    private AdminDtos() {
    }

    record AdminUserView(
            UUID id,
            String email,
            String displayName,
            UserRole role,
            UserStatus status,
            ReviewStatus reviewStatus,
            boolean emailVerified,
            UiLocale locale,
            Instant createdAt) {

        static AdminUserView of(User user) {
            return new AdminUserView(user.getId(), user.getEmail(), user.getDisplayName(), user.getRole(),
                    user.getStatus(), user.getReviewStatus(), user.isEmailVerified(), user.getLocale(),
                    user.getCreatedAt());
        }
    }

    // image and hasConnectedAccount stay null until profiles (THE-13) and platform connections exist.
    record AdminUserRow(AdminUserView user, String name, FileView image, DocumentView document,
            Boolean hasConnectedAccount) {
    }

    record UserPage(List<AdminUserRow> items, int page, int pageSize, long total, int pageCount) {
    }

    record RejectRequest(String note) {
    }
}
