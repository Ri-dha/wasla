package iq.wasla.campaigns;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import iq.wasla.common.web.ApiException;
import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;
import iq.wasla.reference.ReferenceView;

/** PRD C1, FR-08: what a campaign's fields may hold, as a draft, when published and once open. */
public final class CampaignRules {

    public static final ZoneId BAGHDAD = ZoneId.of("Asia/Baghdad");
    public static final long MAX_BUDGET = 1_000_000_000L;
    static final long MAX_FOLLOWER_MIN = 100_000_000L;
    static final int MAX_NICHES = 3;
    static final int MAX_REQUIREMENTS = 10;
    private static final int SUMMARY_LENGTH = 160;
    private static final String DEFAULT_COUNTRY = "IQ";
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?؟])\\s");

    private CampaignRules() {
    }

    record Checked(String title, String summary, String brief, List<String> requirements, Set<Platform> platforms,
            Set<DeliverableFormat> deliverableTypes, Long budgetMin, Long budgetMax, List<String> nicheIds,
            String targetCountry, long followerMin, LocalDate applicationDeadline, LocalDate contentDueDate) {
    }

    /** Deadlines are days in Baghdad: a campaign takes applications to the end of its deadline day there. */
    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(BAGHDAD));
    }

    /** What any save must satisfy; every refused field is named at once. */
    static Checked check(CampaignRequest request, ReferenceView reference) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (request == null) {
            throw ApiException.invalidField("title", "Give the campaign a title");
        }

        String title = strip(request.title());
        if (title == null || title.length() > 120) {
            errors.put("title", "Give the campaign a title of up to 120 characters");
        }
        String brief = strip(request.brief());
        if (brief != null && brief.length() > 4000) {
            errors.put("brief", "Keep the brief to 4,000 characters");
        }
        String summary = strip(request.summary());
        if (summary != null && summary.length() > SUMMARY_LENGTH) {
            errors.put("summary", "Keep the summary to 160 characters");
        } else if (summary == null && brief != null) {
            summary = firstSentence(brief);
        }

        List<String> requirements = orEmpty(request.requirements()).stream()
                .map(CampaignRules::strip).filter(Objects::nonNull).toList();
        if (requirements.size() > MAX_REQUIREMENTS || requirements.stream().anyMatch(line -> line.length() > 200)) {
            errors.put("requirements", "Up to 10 lines of up to 200 characters each");
        }

        Set<Platform> platforms = EnumSet.noneOf(Platform.class);
        for (String value : orEmpty(request.platforms())) {
            Platform.parse(value).ifPresentOrElse(platforms::add,
                    () -> errors.put("platforms", "Choose Instagram, TikTok or YouTube"));
        }
        Set<DeliverableFormat> types = EnumSet.noneOf(DeliverableFormat.class);
        for (String value : orEmpty(request.deliverableTypes())) {
            DeliverableFormat.parse(value).ifPresentOrElse(types::add,
                    () -> errors.put("deliverableTypes", "Choose post, reel, story or video"));
        }
        if (!platforms.isEmpty() && !offeredBy(platforms, types)) {
            errors.putIfAbsent("deliverableTypes", "Choose content types that the chosen platforms have");
        }

        Long budgetMin = amount(request.budgetMin(), 1, MAX_BUDGET).orElse(null);
        if (request.budgetMin() != null && budgetMin == null) {
            errors.put("budgetMin", "Enter a budget in whole dinars, up to 1,000,000,000");
        }
        Long budgetMax = amount(request.budgetMax(), 1, MAX_BUDGET).orElse(null);
        if (request.budgetMax() != null && budgetMax == null) {
            errors.put("budgetMax", "Enter a budget in whole dinars, up to 1,000,000,000");
        } else if (budgetMin != null && budgetMax != null && budgetMin > budgetMax) {
            errors.put("budgetMax", "The highest budget cannot be below the lowest");
        }

        List<String> nicheIds = new ArrayList<>(new LinkedHashSet<>(orEmpty(request.nicheIds())));
        if (nicheIds.size() > MAX_NICHES || !known(reference.niches(), nicheIds)) {
            errors.put("nicheIds", "Choose up to 3 niches from the list");
        }
        String country = strip(request.targetCountry());
        if (country == null) {
            country = DEFAULT_COUNTRY;
        } else if (!known(reference.countries(), List.of(country))) {
            errors.put("targetCountry", "Choose a country from the list");
        }
        Long followerMin = request.followerMin() == null ? Long.valueOf(0)
                : amount(request.followerMin(), 0, MAX_FOLLOWER_MIN).orElse(null);
        if (followerMin == null) {
            errors.put("followerMin", "Enter a whole number of followers, 0 for no minimum");
        }

        LocalDate deadline = day(request.applicationDeadline(), "applicationDeadline", errors);
        LocalDate contentDue = day(request.contentDueDate(), "contentDueDate", errors);
        if (deadline != null && contentDue != null && contentDue.isBefore(deadline)) {
            errors.put("contentDueDate", "Content is due on or after the application deadline");
        }

        if (!errors.isEmpty()) {
            throw ApiException.invalidFields(errors);
        }
        return new Checked(title, summary, brief, requirements, platforms, types, budgetMin, budgetMax, nicheIds,
                country, followerMin, deadline, contentDue);
    }

    /** PRD C1: every field a campaign needs before creators may see it. Empty when it can be published. */
    static Map<String, String> missingToPublish(Campaign campaign, LocalDate today) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (campaign.getBrief() == null) {
            errors.put("brief", "Write the brief");
        }
        if (campaign.getPlatforms().isEmpty()) {
            errors.put("platforms", "Choose at least one platform");
        }
        if (campaign.getDeliverableTypes().isEmpty()) {
            errors.put("deliverableTypes", "Choose at least one content type");
        } else if (!campaign.getPlatforms().isEmpty()
                && !offeredBy(campaign.getPlatforms(), campaign.getDeliverableTypes())) {
            errors.put("deliverableTypes", "Choose content types that the chosen platforms have");
        }
        if (campaign.getBudgetMin() == null) {
            errors.put("budgetMin", "Enter the lowest budget");
        }
        if (campaign.getBudgetMax() == null) {
            errors.put("budgetMax", "Enter the highest budget");
        }
        if (campaign.getNicheIds().isEmpty() || campaign.getNicheIds().size() > MAX_NICHES) {
            errors.put("nicheIds", "Choose 1 to 3 niches");
        }
        LocalDate deadline = campaign.getApplicationDeadline();
        if (deadline == null || deadline.isBefore(today)) {
            errors.put("applicationDeadline", "Choose an application deadline of today or later");
        }
        LocalDate contentDue = campaign.getContentDueDate();
        if (contentDue == null || (deadline != null && contentDue.isBefore(deadline))) {
            errors.put("contentDueDate", "Choose a content due date on or after the application deadline");
        }
        return errors;
    }

    /** The first field locked on an open campaign that {@code input} would change, if any. */
    static Optional<String> lockedChange(Campaign campaign, Checked input) {
        Map<String, Boolean> same = new LinkedHashMap<>();
        same.put("platforms", campaign.getPlatforms().equals(input.platforms()));
        same.put("deliverableTypes", campaign.getDeliverableTypes().equals(input.deliverableTypes()));
        same.put("budgetMin", Objects.equals(campaign.getBudgetMin(), input.budgetMin()));
        same.put("budgetMax", Objects.equals(campaign.getBudgetMax(), input.budgetMax()));
        same.put("nicheIds", Set.copyOf(campaign.getNicheIds()).equals(Set.copyOf(input.nicheIds())));
        same.put("targetCountry", campaign.getTargetCountry().equals(input.targetCountry()));
        same.put("followerMin", campaign.getFollowerMin() == input.followerMin());
        return same.entrySet().stream().filter(entry -> !entry.getValue()).map(Map.Entry::getKey).findFirst();
    }

    private static boolean offeredBy(Set<Platform> platforms, Set<DeliverableFormat> types) {
        return types.stream().allMatch(type -> platforms.stream().anyMatch(platform -> platform.formats().contains(type)));
    }

    private static boolean known(List<ReferenceView.ReferenceItem> items, List<String> ids) {
        return ids.stream().allMatch(id -> items.stream().anyMatch(item -> item.id().equals(id)));
    }

    public static Optional<Long> amount(BigDecimal value, long min, long max) {
        if (value == null || value.stripTrailingZeros().scale() > 0
                || value.compareTo(BigDecimal.valueOf(min)) < 0 || value.compareTo(BigDecimal.valueOf(max)) > 0) {
            return Optional.empty();
        }
        return Optional.of(value.longValueExact());
    }

    private static LocalDate day(String value, String field, Map<String, String> errors) {
        String text = strip(value);
        if (text == null) {
            return null;
        }
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            errors.put(field, "Enter a date as YYYY-MM-DD");
            return null;
        }
    }

    private static String firstSentence(String brief) {
        String sentence = SENTENCE_END.split(brief, 2)[0].strip();
        return sentence.length() <= SUMMARY_LENGTH ? sentence : sentence.substring(0, SUMMARY_LENGTH).strip();
    }

    private static String strip(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? List.of() : list.stream().filter(Objects::nonNull).toList();
    }
}
