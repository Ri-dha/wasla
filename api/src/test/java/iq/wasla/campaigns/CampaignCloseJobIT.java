package iq.wasla.campaigns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import iq.wasla.IntegrationTest;
import iq.wasla.common.audit.AuditLog;
import iq.wasla.common.audit.AuditLogRepository;
import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

/** FR-09, FR-12, NFR-03: the daily job that closes campaigns after their application deadline (C-08). */
class CampaignCloseJobIT extends IntegrationTest {

    @Autowired
    CampaignCloseJob job;

    @Autowired
    AuditLogRepository auditRows;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    ApplicationContext context;

    UUID brandProfile;

    @BeforeEach
    void createBrand() {
        brandProfile = RlsContext.asSystem(tx, () -> {
            UUID user = jdbc.queryForObject("""
                    insert into users (email, role, display_name, review_status, email_verified_at)
                    values (?, 'BRAND', 'Job brand', 'APPROVED', now()) returning id
                    """, UUID.class, "job-" + UUID.randomUUID() + "@example.com");
            return jdbc.queryForObject("insert into brand_profiles (user_id, name) values (?, 'Job brand') returning id",
                    UUID.class, user);
        });
    }

    @Test
    @DisplayName("FR-12: a campaign with deadline 20 March is open at 23:59 Baghdad time that day and closed at 00:05 on the 21st")
    void closesAfterMidnightInBaghdad() {
        UUID campaign = campaign("OPEN", "2027-03-20");

        assertThat(job.closeExpired(baghdad("2027-03-20T23:59:00"))).isZero();
        assertThat(state(campaign)).isEqualTo("OPEN");
        assertThat(audit(campaign)).isEmpty();

        job.closeExpired(baghdad("2027-03-21T00:05:00"));
        assertThat(state(campaign)).isEqualTo("CLOSED");
        assertThat(closedAt(campaign)).isNotNull();
        assertThat(audit(campaign)).extracting(AuditLog::getAction, AuditLog::getFromState, AuditLog::getToState, AuditLog::getActorId)
                .containsExactly(tuple("closed_after_deadline", "OPEN", "CLOSED", null));
    }

    @Test
    @DisplayName("FR-09: drafts, campaigns already closed and campaigns still inside their deadline are untouched; a second run changes nothing")
    void leavesTheRestAlone() {
        UUID expired = campaign("OPEN", "2027-03-20");
        UUID lastDay = campaign("OPEN", "2027-03-21");
        UUID draft = campaign("DRAFT", "2027-03-20");
        UUID closed = campaign("CLOSED", "2027-03-01");
        Instant closedBefore = closedAt(closed);
        Clock clock = baghdad("2027-03-21T00:05:00");

        job.closeExpired(clock);
        assertThat(job.closeExpired(clock)).isZero();

        assertThat(state(expired)).isEqualTo("CLOSED");
        assertThat(state(lastDay)).isEqualTo("OPEN");
        assertThat(state(draft)).isEqualTo("DRAFT");
        assertThat(state(closed)).isEqualTo("CLOSED");
        assertThat(closedAt(closed)).isEqualTo(closedBefore);
        assertThat(audit(expired)).hasSize(1);
        assertThat(audit(lastDay)).isEmpty();
        assertThat(audit(draft)).isEmpty();
        assertThat(audit(closed)).isEmpty();
    }

    @Test
    @DisplayName("C-08: a run as the timer makes it takes the lock row, and a second run inside the lock does nothing")
    void scheduledRunTakesTheLock() {
        UUID longAgo = campaign("OPEN", "2020-01-01");

        job.run();

        Map<String, Object> lock = jdbc.queryForMap(
                "select name, locked_by, lock_until > now() as held from shedlock where name = 'campaign-close'");
        assertThat(lock).containsEntry("name", "campaign-close").containsEntry("held", true);
        assertThat(lock.get("locked_by")).asString().isNotBlank();
        assertThat(state(longAgo)).isEqualTo("CLOSED");

        UUID alsoLongAgo = campaign("OPEN", "2020-01-01");
        job.run();
        assertThat(state(alsoLongAgo)).isEqualTo("OPEN");
        assertThat(jdbc.queryForObject("select count(*) from shedlock where name = 'campaign-close'", Integer.class)).isOne();
    }

    @Test
    @DisplayName("C-08: the timer is off in the test profile, so no background run interferes with other tests")
    void timerIsOffInTests() {
        assertThat(context.getBeansOfType(ScheduledAnnotationBeanPostProcessor.class)).isEmpty();
    }

    /** A campaign in {@code state} with every field, made the way the API makes one: a draft first. */
    private UUID campaign(String state, String deadline) {
        return RlsContext.asSystem(tx, () -> {
            UUID id = jdbc.queryForObject("""
                    insert into campaigns (brand_profile_id, title, brief, budget_min, budget_max, application_deadline, content_due_date)
                    values (?, 'Job campaign', 'Brief', 100000, 200000, ?::date, ?::date + 10) returning id
                    """, UUID.class, brandProfile, deadline, deadline);
            jdbc.update("insert into campaign_platforms (campaign_id, platform) values (?, 'INSTAGRAM')", id);
            jdbc.update("insert into campaign_deliverable_types (campaign_id, deliverable_type) values (?, 'REEL')", id);
            jdbc.update("insert into campaign_niches (campaign_id, position, niche_id) values (?, 0, 'food')", id);
            if (!state.equals("DRAFT")) {
                jdbc.update("update campaigns set state = 'OPEN', published_at = now() where id = ?", id);
            }
            if (state.equals("CLOSED")) {
                jdbc.update("update campaigns set state = 'CLOSED', closed_at = now() where id = ?", id);
            }
            return id;
        });
    }

    private static Clock baghdad(String localTime) {
        return Clock.fixed(LocalDateTime.parse(localTime).atZone(CampaignRules.BAGHDAD).toInstant(), ZoneOffset.UTC);
    }

    private String state(UUID id) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("select state from campaigns where id = ?", String.class, id));
    }

    private Instant closedAt(UUID id) {
        Timestamp closedAt = RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select closed_at from campaigns where id = ?", Timestamp.class, id));
        return closedAt == null ? null : closedAt.toInstant();
    }

    private List<AuditLog> audit(UUID campaignId) {
        return RlsContext.asSystem(tx, () -> auditRows.findByEntityTypeAndEntityIdOrderByCreatedAtAsc("campaign", campaignId));
    }
}
