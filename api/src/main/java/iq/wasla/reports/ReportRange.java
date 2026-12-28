package iq.wasla.reports;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.common.web.ApiException;
import iq.wasla.reports.ReportViews.ReportRangeView;

/** The days a report covers, both ends included, as calendar days in Baghdad. */
record ReportRange(String period, LocalDate from, LocalDate to) {

    static final String THIS_MONTH = "this_month";
    static final String LAST_6_MONTHS = "last_6_months";
    static final String THIS_YEAR = "this_year";
    static final String CUSTOM = "custom";
    static final int MAX_CUSTOM_MONTHS = 24;

    /** {@code period} defaults to the last 6 months; {@code from} and {@code to} are read only for a custom range. */
    static ReportRange resolve(String period, String from, String to, LocalDate today) {
        String wanted = period == null || period.isBlank() ? LAST_6_MONTHS : period.strip().toLowerCase(Locale.ROOT);
        YearMonth month = YearMonth.from(today);
        return switch (wanted) {
            case THIS_MONTH -> new ReportRange(wanted, month.atDay(1), month.atEndOfMonth());
            case LAST_6_MONTHS -> new ReportRange(wanted, month.minusMonths(5).atDay(1), month.atEndOfMonth());
            case THIS_YEAR -> new ReportRange(wanted, today.withDayOfYear(1), LocalDate.of(today.getYear(), 12, 31));
            case CUSTOM -> custom(from, to);
            default -> throw ApiException.invalidField("period",
                    "Choose this_month, last_6_months, this_year or custom");
        };
    }

    private static ReportRange custom(String from, String to) {
        Map<String, String> errors = new LinkedHashMap<>();
        LocalDate first = day(from, "from", errors);
        LocalDate last = day(to, "to", errors);
        if (!errors.isEmpty()) {
            throw ApiException.invalidFields(errors);
        }
        if (first.isAfter(last)) {
            throw ApiException.invalidField("from", "The first day cannot be after the last");
        }
        if (!last.isBefore(first.plusMonths(MAX_CUSTOM_MONTHS))) {
            throw ApiException.invalidField("to", "Choose a range of at most 24 months");
        }
        return new ReportRange(CUSTOM, first, last);
    }

    private static LocalDate day(String value, String field, Map<String, String> errors) {
        try {
            if (value != null && !value.isBlank()) {
                return LocalDate.parse(value.strip());
            }
        } catch (DateTimeParseException e) {
            // answered below
        }
        errors.put(field, "Give a day as YYYY-MM-DD");
        return null;
    }

    Timestamp start() {
        return Timestamp.from(from.atStartOfDay(CampaignRules.BAGHDAD).toInstant());
    }

    /** The first moment after the range. */
    Timestamp end() {
        return Timestamp.from(to.plusDays(1).atStartOfDay(CampaignRules.BAGHDAD).toInstant());
    }

    /** Every month the range touches, as {@code YYYY-MM}, oldest first. */
    List<String> months() {
        List<String> months = new ArrayList<>();
        for (YearMonth month = YearMonth.from(from); !month.isAfter(YearMonth.from(to)); month = month.plusMonths(1)) {
            months.add(month.toString());
        }
        return months;
    }

    ReportRangeView view() {
        return new ReportRangeView(period, from, to);
    }
}
