package iq.wasla.deals;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import iq.wasla.deals.DealViews.PaymentRowView;
import iq.wasla.deals.DealViews.PaymentView;

/**
 * PRD P4: the payments list as a CSV file Excel opens: UTF-8 with a byte order mark, ISO dates, whole
 * IQD. A payment closed by an admin has {@code _closed} after its state.
 */
final class PaymentCsv {

    static final String HEADER = "campaign,brand,creator,payment,of,amount,currency,due_date,state,days_overdue,"
            + "reference,marked_paid_at,confirmed_at,deal_id,payment_id";

    private PaymentCsv() {
    }

    static byte[] of(List<PaymentRowView> rows) {
        String lines = rows.stream().map(PaymentCsv::line).collect(Collectors.joining());
        return ("\uFEFF" + HEADER + "\r\n" + lines).getBytes(StandardCharsets.UTF_8);
    }

    private static String line(PaymentRowView row) {
        PaymentView payment = row.payment();
        return Stream.<Object>of(row.campaign().title(), row.brand() == null ? "" : row.brand().name(),
                        row.creator() == null ? "" : row.creator().displayName(), payment.sequence(), row.of(), payment.amount(),
                        payment.currency(), payment.dueDate(),
                        payment.closedByAdminAt() == null ? payment.state() : payment.state() + "_closed",
                        row.daysOverdue(), payment.reference(), payment.markedPaidAt(), payment.confirmedAt(),
                        row.deal().id(), payment.id())
                .map(value -> cell(Objects.toString(value, "")))
                .collect(Collectors.joining(",")) + "\r\n";
    }

    // A leading =, +, - or @ would run as a formula in a spreadsheet; the apostrophe makes it text.
    private static String cell(String text) {
        String safe = !text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0 ? "'" + text : text;
        return safe.matches("(?s).*[\",\r\n].*") ? '"' + safe.replace("\"", "\"\"") + '"' : safe;
    }
}
