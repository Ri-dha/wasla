package iq.wasla.notifications;

import java.util.UUID;

import iq.wasla.notifications.NotificationViews.TargetView;

/** Where a notice leads: for the website as a target, for an email as a path under {@code /{locale}}. */
final class NotificationLinks {

    static final String SETTINGS_PATH = "/settings#email-notices";

    private NotificationLinks() {
    }

    static TargetView target(NotificationKind kind, UUID campaignId, UUID dealId) {
        return target(kind, NotificationFacts.NONE, campaignId, dealId);
    }

    static TargetView target(NotificationKind kind, NotificationFacts facts, UUID campaignId, UUID dealId) {
        if (facts.forAdmin() && dealId != null) {
            return new TargetView("admin_deal", dealId.toString(), null);
        }
        return switch (kind.target()) {
            case DEAL_TERMS -> deal(dealId, "terms");
            case DEAL_WORK -> deal(dealId, "work");
            case DEAL_MESSAGES -> deal(dealId, "messages");
            case CAMPAIGN -> campaignId == null ? simple("notifications") : new TargetView("campaign", campaignId.toString(), null);
            case APPLICANTS -> campaignId == null ? simple("applications") : new TargetView("applicants", campaignId.toString(), null);
            case APPLICATIONS -> simple("applications");
            case PAYMENTS -> simple("payments");
            case PROFILE -> simple("profile");
            case ADMIN_USERS -> simple("admin_users");
        };
    }

    static String path(TargetView target) {
        return switch (target.type()) {
            case "deal" -> "/deals/" + target.id() + switch (target.tab()) {
                case "work" -> "/work";
                case "messages" -> "/messages";
                default -> "";
            };
            case "applicants", "campaign" -> "/campaigns/" + target.id();
            case "admin_deal" -> "/admin/deals?deal=" + target.id();
            case "applications" -> "/applications";
            case "payments" -> "/payments";
            case "profile" -> "/profile";
            case "admin_users" -> "/admin/users";
            default -> "/notifications";
        };
    }

    private static TargetView deal(UUID dealId, String tab) {
        return dealId == null ? simple("notifications") : new TargetView("deal", dealId.toString(), tab);
    }

    private static TargetView simple(String type) {
        return new TargetView(type, null, null);
    }
}
