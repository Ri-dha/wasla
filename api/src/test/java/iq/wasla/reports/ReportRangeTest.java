package iq.wasla.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;

import iq.wasla.common.web.ApiException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** THE-39: the period a report covers. */
class ReportRangeTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 3, 12);

    @Test
    @DisplayName("each named period resolves to whole months in Baghdad, the last 6 months by default")
    void namedPeriods() {
        assertThat(ReportRange.resolve(null, null, null, TODAY))
                .isEqualTo(new ReportRange("last_6_months", LocalDate.of(2026, 10, 1), LocalDate.of(2027, 3, 31)));
        assertThat(ReportRange.resolve("this_month", "2020-01-01", "2020-02-01", TODAY))
                .isEqualTo(new ReportRange("this_month", LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 31)));
        assertThat(ReportRange.resolve("this_year", null, null, TODAY))
                .isEqualTo(new ReportRange("this_year", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31)));
        assertThat(ReportRange.resolve("last_6_months", null, null, TODAY).months())
                .containsExactly("2026-10", "2026-11", "2026-12", "2027-01", "2027-02", "2027-03");
    }

    @Test
    @DisplayName("a range starts and ends at midnight in Baghdad, three hours ahead of UTC")
    void boundsAreBaghdadMidnights() {
        ReportRange march = ReportRange.resolve("this_month", null, null, TODAY);

        assertThat(march.start().toInstant()).isEqualTo(Instant.parse("2027-02-28T21:00:00Z"));
        assertThat(march.end().toInstant()).isEqualTo(Instant.parse("2027-03-31T21:00:00Z"));
    }

    @Test
    @DisplayName("a custom range needs both days in order and spans at most 24 months")
    void customRange() {
        assertThat(ReportRange.resolve("custom", "2025-01-01", "2026-12-31", TODAY).months()).hasSize(24);
        assertThat(ReportRange.resolve("custom", "2027-02-10", "2027-02-10", TODAY).months()).containsExactly("2027-02");

        for (String[] refused : new String[][] {{"2025-01-01", "2027-01-01"}, {"2027-03-02", "2027-03-01"},
                {null, "2027-03-01"}, {"2027-03-01", null}, {"03/01/2027", "2027-03-01"}, {"2027-02-30", "2027-03-01"}}) {
            assertThatThrownBy(() -> ReportRange.resolve("custom", refused[0], refused[1], TODAY))
                    .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo("validation_failed"));
        }
        assertThatThrownBy(() -> ReportRange.resolve("last_year", null, null, TODAY)).isInstanceOf(ApiException.class);
    }
}
