package iq.wasla.notifications;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import iq.wasla.common.mail.EmailSender;
import iq.wasla.common.mail.EmailTemplates;
import iq.wasla.common.mail.MailConfig;
import iq.wasla.common.mail.MailSendException;
import iq.wasla.common.mail.RenderedEmail;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.common.security.WaslaSecurityProperties;
import iq.wasla.notifications.NotificationViews.TargetView;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FR-30: the email of each notice, in the reader's language, unless they turned its topic off.
 *
 * <p>A notice is written by the database with {@code email_state = PENDING}. After the request
 * that caused it, {@link #wake} has the mail executor claim what is pending, send it and mark it
 * sent, so nothing here holds or fails a request. A claim is one statement, so two senders never
 * take the same notice; one left claimed by an instance that stopped is claimed again by the
 * reminder job after {@code wasla.notifications.email-retry-after}.
 *
 * <p>Applications are grouped: the first to a campaign is emailed at once and opens a window on
 * the campaign; later ones are held, and when the window ends the job sends one email for them.
 * A thread's notice is emailed when it is written and not when a further message updates it.
 */
@Component
public class NotificationEmails {

    private static final Logger log = LoggerFactory.getLogger(NotificationEmails.class);

    private static final int BATCH = 50;
    private static final Map<String, String> PLATFORM_NAMES = Map.of("instagram", "Instagram", "tiktok", "TikTok",
            "youtube", "YouTube");
    static final int EXCERPT_LENGTH = 140;

    private static final String CLAIM = """
            update notifications n
            set email_state = 'SENDING', email_attempts = n.email_attempts + 1, email_attempt_at = ?, updated_at = ?
            from users u
            where u.id = n.user_id
              and n.id in (select c.id from notifications c
                           where (c.email_state = 'PENDING' or (c.email_state = 'SENDING' and c.email_attempt_at < ?))
                             and c.email_attempts < ?
                           order by c.event_at limit ? for update skip locked)
            returning n.id, n.user_id, n.kind, n.params::text, n.campaign_id, n.deal_id, n.email_attempts,
                      u.email, u.locale, u.display_name, u.status, n.event_at
            """;

    private record Claimed(UUID id, UUID userId, String kind, String params, UUID campaignId, UUID dealId, int attempts,
            String email, String locale, String name, String status, Instant eventAt) {
    }

    private record Digest(List<Claimed> held) {
    }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final NotificationPrefs prefs;
    private final EmailTemplates templates;
    private final EmailSender sender;
    private final TaskExecutor executor;
    private final MessageSource messages;
    private final NotificationProperties properties;
    private final String webBaseUrl;
    private final int autoConfirmDays;
    private final Clock clock;
    private final AtomicBoolean queued = new AtomicBoolean();
    private final AtomicInteger running = new AtomicInteger();

    NotificationEmails(JdbcTemplate jdbc, TransactionTemplate tx, NotificationPrefs prefs, EmailTemplates templates,
            EmailSender sender, @Qualifier(MailConfig.MAIL_TASK_EXECUTOR) TaskExecutor executor, MessageSource messages,
            NotificationProperties properties, WaslaSecurityProperties security,
            @Value("${wasla.payments.auto-confirm-days}") int autoConfirmDays, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.prefs = prefs;
        this.templates = templates;
        this.sender = sender;
        this.executor = executor;
        this.messages = messages;
        this.properties = properties;
        this.webBaseUrl = security.webBaseUrl();
        this.autoConfirmDays = autoConfirmDays;
        this.clock = clock;
    }

    /** Sends what is pending on the mail executor. Never blocks and never throws; one run is queued at a time. */
    public void wake() {
        if (!properties.emailEnabled() || !queued.compareAndSet(false, true)) {
            return;
        }
        try {
            executor.execute(() -> {
                running.incrementAndGet();
                queued.set(false);
                try {
                    dispatch(clock);
                } catch (RuntimeException e) {
                    log.warn("Notification emails not sent, the reminder job will try again. reason={}", e.getClass().getSimpleName());
                } finally {
                    running.decrementAndGet();
                }
            });
        } catch (TaskRejectedException e) {
            queued.set(false);
            log.warn("Notification emails wait for the reminder job: the mail queue is full");
        }
    }

    /** Whether no run started by {@link #wake} is queued or under way. */
    boolean idle() {
        return !queued.get() && running.get() == 0;
    }

    /**
     * Claims and sends every pending email, and every one claimed too long ago; returns how many were sent.
     * One run at a time, oldest notice first: which application opens a campaign's window depends on the order.
     */
    public synchronized int dispatch(Clock clock) {
        if (!properties.emailEnabled()) {
            RlsContext.asSystem(tx, () -> jdbc.update(
                    "update notifications set email_state = 'NONE' where email_state in ('PENDING', 'SENDING', 'HELD')"));
            return 0;
        }
        int sent = 0;
        while (true) {
            Instant now = clock.instant();
            List<Claimed> batch = RlsContext.asSystem(tx, () -> jdbc.query(CLAIM, NotificationEmails::claimed,
                    Timestamp.from(now), Timestamp.from(now), Timestamp.from(now.minus(properties.emailRetryAfter())),
                    properties.emailMaxAttempts(), BATCH));
            for (Claimed claimed : batch.stream().sorted(Comparator.comparing(Claimed::eventAt)).toList()) {
                if (deliver(claimed, now)) {
                    sent++;
                }
            }
            if (batch.size() < BATCH) {
                return sent;
            }
        }
    }

    /** The grouped application emails whose window has ended by {@code clock}; returns how many were sent. */
    public int sendApplicationDigests(Clock clock) {
        if (!properties.emailEnabled()) {
            return 0;
        }
        Instant now = clock.instant();
        Timestamp ended = Timestamp.from(now.minus(properties.applicationEmailWindow()));
        List<UUID> campaigns = RlsContext.asSystem(tx, () -> jdbc.queryForList(
                "select id from campaigns where application_mail_window_at <= ?", UUID.class, ended));
        int sent = 0;
        for (UUID campaignId : campaigns) {
            Digest digest = RlsContext.asSystem(tx, () -> closeWindow(campaignId, ended, now));
            if (digest != null && send(digest)) {
                sent++;
            }
        }
        return sent;
    }

    private boolean deliver(Claimed claimed, Instant now) {
        try {
            NotificationKind kind = NotificationKind.find(claimed.kind()).orElse(null);
            if (kind == null || !"ACTIVE".equals(claimed.status())) {
                mark(claimed.id(), "NONE", null);
                return false;
            }
            NotificationFacts facts = NotificationFacts.of(kind, claimed.params(), autoConfirmDays);
            NotificationTopic topic = facts.topic(kind);
            if (!RlsContext.asSystem(tx, () -> prefs.emailOn(claimed.userId(), topic))) {
                mark(claimed.id(), "OFF", null);
                return false;
            }
            if (kind == NotificationKind.APPLICATION_RECEIVED && claimed.campaignId() != null
                    && !RlsContext.asSystem(tx, () -> opensWindow(claimed, now))) {
                return false;
            }
            RenderedEmail email = render(kind, templateOf(kind, facts), claimed, facts);
            sender.send(claimed.email(), email.subject(), email.textBody(), email.htmlBody());
            mark(claimed.id(), "SENT", now);
            return true;
        } catch (RuntimeException e) {
            log.warn("Notification email '{}' not sent. notification={} user={} attempt={} reason={}", claimed.kind(),
                    claimed.id(), claimed.userId(), claimed.attempts(), reason(e));
            if (claimed.attempts() >= properties.emailMaxAttempts()) {
                mark(claimed.id(), "FAILED", null);
            }
            return false;
        }
    }

    /** True when this application is the campaign's first since the last window: it is emailed now. Otherwise it is held. */
    private boolean opensWindow(Claimed claimed, Instant now) {
        Timestamp open = jdbc.queryForObject("select application_mail_window_at from campaigns where id = ? for update",
                Timestamp.class, claimed.campaignId());
        if (open == null) {
            jdbc.update("update campaigns set application_mail_window_at = ? where id = ?", Timestamp.from(now), claimed.campaignId());
            return true;
        }
        jdbc.update("update notifications set email_state = 'HELD' where id = ?", claimed.id());
        return false;
    }

    /**
     * Marks what the campaign's window held as sent and opens the next window, or closes the
     * window when it held nothing. Holding an application needs the campaign's row lock, taken
     * here first, so none joins while this runs.
     */
    private Digest closeWindow(UUID campaignId, Timestamp ended, Instant now) {
        Timestamp open = jdbc.queryForObject("select application_mail_window_at from campaigns where id = ? for update",
                Timestamp.class, campaignId);
        if (open == null || open.after(ended)) {
            return null;
        }
        List<Claimed> held = jdbc.query("""
                select n.id, n.user_id, n.kind, n.params::text, n.campaign_id, n.deal_id, n.email_attempts,
                       u.email, u.locale, u.display_name, u.status, n.event_at
                from notifications n join users u on u.id = n.user_id
                where n.campaign_id = ? and n.kind = 'application_received' and n.email_state = 'HELD'
                order by n.event_at
                """, NotificationEmails::claimed, campaignId);
        boolean send = !held.isEmpty() && "ACTIVE".equals(held.getFirst().status())
                && prefs.emailOn(held.getFirst().userId(), NotificationTopic.APPLICATIONS);
        jdbc.update("""
                update notifications set email_state = ?, email_sent_at = ?
                where campaign_id = ? and kind = 'application_received' and email_state = 'HELD'
                """, send ? "SENT" : "OFF", send ? Timestamp.from(now) : null, campaignId);
        jdbc.update("update campaigns set application_mail_window_at = ? where id = ?", send ? Timestamp.from(now) : null, campaignId);
        return send ? new Digest(held) : null;
    }

    private boolean send(Digest digest) {
        Claimed first = digest.held().getFirst();
        try {
            NotificationFacts facts = NotificationFacts.of(NotificationKind.APPLICATION_RECEIVED, first.params(), autoConfirmDays);
            int count = digest.held().size();
            RenderedEmail email = count == 1
                    ? render(NotificationKind.APPLICATION_RECEIVED, "notice.application_received", first, facts)
                    : render(NotificationKind.APPLICATION_RECEIVED, "notice.applications_received", first,
                            new NotificationFacts(null, facts.campaignTitle(), null, count, null, null, false));
            sender.send(first.email(), email.subject(), email.textBody(), email.htmlBody());
            return true;
        } catch (RuntimeException e) {
            log.warn("Grouped application email not sent. campaign={} user={} reason={}", first.campaignId(), first.userId(), reason(e));
            return false;
        }
    }

    private RenderedEmail render(NotificationKind kind, String templateKey, Claimed to, NotificationFacts facts) {
        Locale locale = Locale.forLanguageTag(to.locale());
        TargetView target = NotificationLinks.target(kind, facts, to.campaignId(), to.dealId());
        String site = webBaseUrl + "/" + to.locale();
        Map<String, String> vars = new HashMap<>();
        vars.put("name", to.name());
        vars.put("actor", facts.actorName() == null ? messages.getMessage("email.brand", null, locale) : facts.actorName());
        vars.put("campaign", facts.campaignTitle() == null ? "" : facts.campaignTitle());
        vars.put("amount", facts.amount() == null ? "" : String.format(Locale.ROOT, "%,d IQD", facts.amount()));
        vars.put("count", facts.count() == null ? "" : facts.count().toString());
        vars.put("detail", facts.detail() == null ? "" : facts.detail());
        if (kind == NotificationKind.PLATFORM_DISCONNECTED) {
            vars.put("detail", PLATFORM_NAMES.getOrDefault(facts.detail(), vars.get("detail")));
        }
        vars.put("settings", site + NotificationLinks.SETTINGS_PATH);
        vars.put(EmailTemplates.LINK, site + NotificationLinks.path(target));
        if (kind == NotificationKind.MESSAGE_RECEIVED && facts.detail() != null) {
            String excerpt = facts.detail();
            vars.put(EmailTemplates.NOTE, excerpt.length() > EXCERPT_LENGTH ? excerpt.substring(0, EXCERPT_LENGTH) : excerpt);
        }
        if (facts.note() != null) {
            vars.put(EmailTemplates.NOTE, facts.note());
        }
        // The account footer is worded for admins; a creator's own platform notice has its own.
        String footer = kind == NotificationKind.PLATFORM_DISCONNECTED ? "platforms" : facts.topic(kind).json();
        return templates.render(templateKey, "notice", "notice.footer." + footer, locale, vars);
    }

    /** A settled dispute has one email per outcome; an admin's notice of a dispute has its own wording. */
    private static String templateOf(NotificationKind kind, NotificationFacts facts) {
        String key = "notice." + kind.json();
        if (kind == NotificationKind.DISPUTE_SETTLED) {
            return key + "." + (Set.of("return_to_active", "complete", "cancel").contains(facts.detail()) ? facts.detail()
                    : "return_to_active");
        }
        return facts.forAdmin() ? key + ".admin" : key;
    }

    private void mark(UUID id, String state, Instant sentAt) {
        RlsContext.asSystem(tx, () -> jdbc.update("update notifications set email_state = ?, email_sent_at = ? where id = ?",
                state, sentAt == null ? null : Timestamp.from(sentAt), id));
    }

    private static Claimed claimed(java.sql.ResultSet row, int index) throws java.sql.SQLException {
        return new Claimed(row.getObject(1, UUID.class), row.getObject(2, UUID.class), row.getString(3), row.getString(4),
                row.getObject(5, UUID.class), row.getObject(6, UUID.class), row.getInt(7), row.getString(8), row.getString(9),
                row.getString(10), row.getString(11), row.getTimestamp(12).toInstant());
    }

    /** A {@link MailSendException} message is safe to log by contract; for anything else only the type is. */
    private static String reason(RuntimeException e) {
        return e instanceof MailSendException ? e.getMessage() : e.getClass().getSimpleName();
    }
}
