package iq.wasla.notifications;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Map;

import iq.wasla.campaigns.CampaignRules;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** The facts of a notice, read from its {@code params}. */
record NotificationFacts(String actorName, String campaignTitle, Long amount, Integer count, String detail, String note,
        boolean forAdmin) {

    static final NotificationFacts NONE = new NotificationFacts(null, null, null, null, null, null, false);

    /** A notice for an admin is always emailed; anyone else's follows the switch of its kind's topic. */
    NotificationTopic topic(NotificationKind kind) {
        return forAdmin ? NotificationTopic.ACCOUNT : kind.topic();
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    /** FR-26: a payment marked paid on day D confirms itself on day D + {@code autoConfirmDays}; that day is its detail. */
    static NotificationFacts of(NotificationKind kind, String params, int autoConfirmDays) {
        Map<String, Object> map = JSON.readValue(params, MAP);
        String detail = text(map.get("detail"));
        if (kind == NotificationKind.PAYMENT_MARKED_PAID) {
            detail = confirmsOn(text(map.get("markedAt")), autoConfirmDays);
        }
        return new NotificationFacts(text(map.get("actorName")), text(map.get("campaignTitle")),
                map.get("amount") instanceof Number amount ? amount.longValue() : null,
                map.get("count") instanceof Number count ? count.intValue() : null, detail,
                // The admin's own words: with a settlement, or as the detail of a campaign they closed.
                kind == NotificationKind.CAMPAIGN_CLOSED_BY_ADMIN ? detail : text(map.get("note")),
                Boolean.TRUE.equals(map.get("forAdmin")));
    }

    private static String confirmsOn(String markedAt, int days) {
        if (markedAt == null) {
            return null;
        }
        try {
            return LocalDate.ofInstant(OffsetDateTime.parse(markedAt).toInstant(), CampaignRules.BAGHDAD).plusDays(days).toString();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }
}
