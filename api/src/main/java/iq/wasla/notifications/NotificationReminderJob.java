package iq.wasla.notifications;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.common.rls.RlsContext;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FR-27, FR-30, PRD P3: what nobody's move causes. Every run, by the day in Baghdad:
 *
 * <ul>
 *   <li>a payment still pending the day after its due date: both sides are told it is overdue;</li>
 *   <li>a payment still pending {@code due-reminder-days} before its due date: the brand is reminded;</li>
 *   <li>a payment still marked paid {@code confirm-reminder-days} before it confirms itself: the creator is reminded;</li>
 *   <li>the grouped application emails whose hour has ended;</li>
 *   <li>every notice email still waiting, such as one an instance claimed and never sent.</li>
 * </ul>
 *
 * Each reminder is recorded on its payment in the statement that writes the notice, so it is sent
 * once. Payments of a deal that is not active or in review are left alone, so a disputed deal and
 * a payment closed at a settlement get no reminder.
 */
@Component
public class NotificationReminderJob {

    private static final Logger log = LoggerFactory.getLogger(NotificationReminderJob.class);

    private static final String OVERDUE = """
            with marked as (
                update payments p set overdue_notified_at = ?
                from deals d
                where d.id = p.deal_id and d.state in ('ACTIVE', 'IN_REVIEW')
                  and p.state = 'PENDING' and p.overdue_notified_at is null and p.due_date < ?
                returning p.id, p.due_date)
            select count(*) from (select app.payment_reminder(id, 'payment_overdue', due_date::text) from marked) sent
            """;

    private static final String DUE_SOON = """
            with marked as (
                update payments p set due_reminded_at = ?
                from deals d
                where d.id = p.deal_id and d.state in ('ACTIVE', 'IN_REVIEW')
                  and p.state = 'PENDING' and p.due_reminded_at is null and p.due_date between ? and ?
                returning p.id, p.due_date)
            select count(*) from (select app.payment_reminder(id, 'payment_due_soon', due_date::text) from marked) sent
            """;

    // The clock starts at the marking, or at the deal's return to work from a dispute if that came later.
    private static final String CONFIRM_SOON = """
            with marked as (
                update payments p set confirm_reminded_for = greatest(p.marked_paid_at, d.work_resumed_at)
                from deals d
                where d.id = p.deal_id and d.state in ('ACTIVE', 'IN_REVIEW')
                  and p.state = 'MARKED_PAID'
                  and p.confirm_reminded_for is distinct from greatest(p.marked_paid_at, d.work_resumed_at)
                  and (greatest(p.marked_paid_at, d.work_resumed_at) at time zone 'Asia/Baghdad')::date between ? and ?
                returning p.id,
                    ((greatest(p.marked_paid_at, d.work_resumed_at) at time zone 'Asia/Baghdad')::date + ?)::text as confirms_on)
            select count(*) from (select app.payment_reminder(id, 'payment_confirm_soon', confirms_on) from marked) sent
            """;

    public record Result(int overdue, int dueSoon, int confirmSoon, int groupedEmails, int emails) {
    }

    private final JdbcTemplate jdbc;
    private final NotificationEmails emails;
    private final NotificationProperties properties;
    private final int autoConfirmDays;
    private final TransactionTemplate tx;
    private final Clock clock;

    NotificationReminderJob(JdbcTemplate jdbc, NotificationEmails emails, NotificationProperties properties,
            @Value("${wasla.payments.auto-confirm-days}") int autoConfirmDays, TransactionTemplate tx, Clock clock) {
        this.jdbc = jdbc;
        this.emails = emails;
        this.properties = properties;
        this.autoConfirmDays = autoConfirmDays;
        this.tx = tx;
        this.clock = clock;
    }

    @Scheduled(cron = "${wasla.jobs.notification-reminders.cron:0 */15 * * * *}", zone = "Asia/Baghdad")
    @SchedulerLock(name = "notification-reminders", lockAtMostFor = "PT10M", lockAtLeastFor = "PT1M")
    public void run() {
        Result result = remind(clock);
        log.info("Reminders: {} overdue, {} due soon, {} confirm soon; {} grouped application email(s), {} notice email(s) sent",
                result.overdue(), result.dueSoon(), result.confirmSoon(), result.groupedEmails(), result.emails());
    }

    /** Everything above by {@code clock}; no lock. */
    public Result remind(Clock clock) {
        LocalDate today = CampaignRules.today(clock);
        Timestamp now = Timestamp.from(clock.instant());
        int overdue = RlsContext.asSystem(tx, () -> jdbc.queryForObject(OVERDUE, Integer.class, now, Date.valueOf(today)));
        int dueSoon = RlsContext.asSystem(tx, () -> jdbc.queryForObject(DUE_SOON, Integer.class, now, Date.valueOf(today),
                Date.valueOf(today.plusDays(properties.dueReminderDays()))));
        // Marked on day D, a payment confirms itself on D + autoConfirmDays; it is reminded from
        // confirmReminderDays before that day until the day before it.
        int confirmSoon = RlsContext.asSystem(tx, () -> jdbc.queryForObject(CONFIRM_SOON, Integer.class,
                Date.valueOf(today.minusDays(autoConfirmDays - 1L)),
                Date.valueOf(today.minusDays((long) autoConfirmDays - properties.confirmReminderDays())), autoConfirmDays));
        int grouped = emails.sendApplicationDigests(clock);
        return new Result(overdue, dueSoon, confirmSoon, grouped, emails.dispatch(clock));
    }
}
