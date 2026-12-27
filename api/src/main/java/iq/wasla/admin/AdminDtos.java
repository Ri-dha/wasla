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
import iq.wasla.deals.DealViews.DealSummaryView;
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

    /** Brands and creators whose accounts were not deleted; admins are not counted. */
    record UserCounts(long total, long brands, long creators) {
    }

    record CampaignCounts(long open, long drafts) {
    }

    /** {@code oldestDays}: whole days in Asia/Baghdad since the longest-waiting dispute was raised; 0 with none. */
    record DisputeCounts(long open, long oldestDays) {
    }

    record DealStateCounts(long negotiating, long active, long inReview, long completed, long cancelled, long disputed) {
    }

    /**
     * {@code signedContracts} counts deals whose terms both sides accepted, against {@code pilotGate}
     * ({@code wasla.admin.pilot-gate}). {@code disputesWaiting} is oldest first, {@code accountsToReview} newest first.
     */
    record OverviewView(UserCounts users, CampaignCounts campaigns, long signedContracts, int pilotGate,
            DisputeCounts disputes, DealStateCounts dealsByState, List<DealSummaryView> disputesWaiting,
            List<AdminUserRow> accountsToReview) {
    }

    /**
     * One row of the audit trail. {@code entityType} is deal, contract_terms, deliverable, payment,
     * campaign, user or account_document. {@code actorName} is the display name of who did it, or
     * "system" with a null {@code actorId} when nobody did; {@code actorRole} is admin, brand or creator.
     */
    record AuditRowView(UUID id, String entityType, UUID entityId, String action, String from, String to, UUID actorId,
            String actorName, String actorRole, Instant at) {

        static final String SYSTEM = "system";
    }
}
