package iq.wasla.deals;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.common.web.ApiException;
import iq.wasla.deals.TermsRequest.DeliverableInput;
import iq.wasla.deals.TermsRequest.PaymentInput;
import iq.wasla.payments.PaymentTrigger;
import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;

import org.springframework.http.HttpStatus;

/** FR-18: what a draft of the terms must satisfy, and what differs between two versions. */
final class TermsRules {

    static final int MAX_REVISIONS = 5;
    static final int MAX_TITLE_LENGTH = 200;
    static final int MAX_DELIVERABLES = 20;
    static final int MAX_PAYMENTS = 12;

    private TermsRules() {
    }

    /**
     * Every refused field is named at once, the same field for every row of a list. Payments that
     * are each valid but do not add up to the price answer {@code payments_mismatch}.
     */
    static TermsContent check(TermsRequest request, LocalDate today) {
        Map<String, String> errors = new LinkedHashMap<>();
        List<TermsDeliverable> deliverables = new ArrayList<>();
        List<DeliverableInput> wanted = request == null || request.deliverables() == null ? List.of() : request.deliverables();
        if (wanted.isEmpty() || wanted.size() > MAX_DELIVERABLES) {
            errors.put("deliverables", "Add between 1 and " + MAX_DELIVERABLES + " deliverables");
        }
        for (DeliverableInput input : wanted) {
            String title = input == null || input.title() == null ? "" : input.title().strip();
            if (title.isEmpty() || title.length() > MAX_TITLE_LENGTH) {
                errors.putIfAbsent("deliverables.title", "Give each deliverable a title of up to " + MAX_TITLE_LENGTH + " characters");
            }
            Platform platform = input == null ? null : parse(input.platform()).flatMap(Platform::parse).orElse(null);
            if (platform == null) {
                errors.putIfAbsent("deliverables.platform", "Choose Instagram, TikTok or YouTube");
            }
            DeliverableFormat type = input == null ? null : parse(input.type()).flatMap(DeliverableFormat::parse).orElse(null);
            if (type == null || (platform != null && !platform.formats().contains(type))) {
                errors.putIfAbsent("deliverables.type", "Choose a kind of content the platform offers");
            }
            LocalDate dueDate = input == null ? null : date(input.dueDate(), today);
            if (dueDate == null) {
                errors.putIfAbsent("deliverables.dueDate", "Choose a date that has not passed");
            }
            deliverables.add(new TermsDeliverable(title, type, platform, dueDate));
        }

        Long price = request == null ? null : CampaignRules.amount(request.price(), 1, CampaignRules.MAX_BUDGET).orElse(null);
        if (price == null) {
            errors.put("price", "Enter a price in whole dinars, up to 1,000,000,000");
        }
        Integer revisions = request == null ? null : request.revisions();
        if (revisions == null || revisions < 0 || revisions > MAX_REVISIONS) {
            errors.put("revisions", "Choose between 0 and " + MAX_REVISIONS + " revisions");
        }
        UsageRights usageRights = request == null ? null : parse(request.usageRights()).flatMap(UsageRights::parse).orElse(null);
        if (usageRights == null) {
            errors.put("usageRights", "Choose the usage rights");
        }

        List<TermsPayment> payments = new ArrayList<>();
        List<PaymentInput> instalments = request == null || request.payments() == null ? List.of() : request.payments();
        if (instalments.isEmpty() || instalments.size() > MAX_PAYMENTS) {
            errors.put("payments", "Add between 1 and " + MAX_PAYMENTS + " payments");
        }
        for (PaymentInput input : instalments) {
            PaymentTrigger trigger = input == null ? null : parse(input.trigger()).flatMap(PaymentTrigger::parse).orElse(null);
            if (trigger == null) {
                errors.putIfAbsent("payments.trigger", "Choose when each payment falls due");
            }
            Long amount = input == null ? null : CampaignRules.amount(input.amount(), 1, CampaignRules.MAX_BUDGET).orElse(null);
            if (amount == null) {
                errors.putIfAbsent("payments.amount", "Enter each payment in whole dinars");
            }
            LocalDate dueDate = input == null ? null : date(input.dueDate(), today);
            if (dueDate == null) {
                errors.putIfAbsent("payments.dueDate", "Choose a date that has not passed");
            }
            payments.add(new TermsPayment(trigger, amount == null ? 0 : amount, dueDate));
        }
        if (!errors.isEmpty()) {
            throw ApiException.invalidFields(errors);
        }
        if (payments.stream().mapToLong(TermsPayment::amount).sum() != price) {
            throw ApiException.aboutField(HttpStatus.BAD_REQUEST, "payments_mismatch", "payments",
                    "The payments must add up to the price");
        }
        return new TermsContent(deliverables, price, revisions, usageRights, payments);
    }

    /** What differs from the version before, in the order the terms page lists it. */
    static List<TermsChangeView> diff(TermsContent before, TermsContent after) {
        List<TermsChangeView> changes = new ArrayList<>();
        if (before.price() != after.price()) {
            changes.add(TermsChangeView.of("price", before.price(), after.price()));
        }
        if (before.revisions() != after.revisions()) {
            changes.add(TermsChangeView.of("revisions", before.revisions(), after.revisions()));
        }
        if (before.usageRights() != after.usageRights()) {
            changes.add(TermsChangeView.of("usageRights", before.usageRights().json(), after.usageRights().json()));
        }
        List<TermsDeliverable> was = before.deliverables();
        List<TermsDeliverable> now = after.deliverables();
        boolean sameList = was.size() == now.size();
        for (int i = 0; sameList && i < was.size(); i++) {
            sameList = was.get(i).title().equals(now.get(i).title()) && was.get(i).type() == now.get(i).type()
                    && was.get(i).platform() == now.get(i).platform();
        }
        if (!sameList) {
            changes.add(TermsChangeView.of("deliverables", was.size(), now.size()));
        } else {
            for (int i = 0; i < was.size(); i++) {
                if (!was.get(i).dueDate().equals(now.get(i).dueDate())) {
                    changes.add(new TermsChangeView("deliverableDueDate", was.get(i).dueDate().toString(),
                            now.get(i).dueDate().toString(), was.get(i).title()));
                }
            }
        }
        // A schedule that only changed because the price did is already covered by the price line.
        boolean sameDates = before.payments().stream().map(TermsPayment::dueDate).toList()
                .equals(after.payments().stream().map(TermsPayment::dueDate).toList());
        if (!schedule(before).equals(schedule(after)) && (before.price() == after.price() || !sameDates)) {
            changes.add(TermsChangeView.of("payments", before.payments().size(), after.payments().size()));
        }
        return changes;
    }

    private static List<String> schedule(TermsContent terms) {
        return terms.payments().stream().map(payment -> payment.amount() + "@" + payment.dueDate()).toList();
    }

    private static Optional<String> parse(String value) {
        return value == null ? Optional.empty() : Optional.of(value.strip());
    }

    private static LocalDate date(String value, LocalDate today) {
        try {
            LocalDate date = value == null ? null : LocalDate.parse(value.strip());
            return date == null || date.isBefore(today) ? null : date;
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
