package iq.wasla.admin;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

import iq.wasla.admin.AdminDtos.AdminUserRow;
import iq.wasla.admin.AdminDtos.CampaignCounts;
import iq.wasla.admin.AdminDtos.DealStateCounts;
import iq.wasla.admin.AdminDtos.DisputeCounts;
import iq.wasla.admin.AdminDtos.OverviewView;
import iq.wasla.admin.AdminDtos.UserCounts;
import iq.wasla.admin.AdminUsersService.StatusFilter;
import iq.wasla.campaigns.CampaignRules;
import iq.wasla.deals.DealAdminReads;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * PRD AD1, FR-03: the platform in numbers, counted from live rows on each load as the signed-in
 * admin, who reads every user, campaign and deal under row-level security.
 */
@Service
class AdminOverviewService {

    private record Counts(UserCounts users, CampaignCounts campaigns, long signedContracts, DealStateCounts deals,
            Timestamp oldestDispute) {
    }

    private final JdbcTemplate jdbc;
    private final AdminUsersService users;
    private final DealAdminReads deals;
    private final int pilotGate;
    private final TransactionTemplate tx;
    private final Clock clock;

    AdminOverviewService(JdbcTemplate jdbc, AdminUsersService users, DealAdminReads deals,
            @Value("${wasla.admin.pilot-gate}") int pilotGate, TransactionTemplate tx, Clock clock) {
        this.jdbc = jdbc;
        this.users = users;
        this.deals = deals;
        this.pilotGate = pilotGate;
        this.tx = tx;
        this.clock = clock;
    }

    OverviewView overview() {
        Counts counts = tx.execute(s -> jdbc.queryForObject("""
                select (select count(*) from users where role = 'BRAND' and status <> 'DELETED') as brands,
                       (select count(*) from users where role = 'CREATOR' and status <> 'DELETED') as creators,
                       (select count(*) from campaigns where state = 'OPEN') as open_campaigns,
                       (select count(*) from campaigns where state = 'DRAFT') as draft_campaigns,
                       (select count(*) from deals where locked_version is not null) as signed,
                       count(*) filter (where d.state = 'NEGOTIATING') as negotiating,
                       count(*) filter (where d.state = 'ACTIVE') as active,
                       count(*) filter (where d.state = 'IN_REVIEW') as in_review,
                       count(*) filter (where d.state = 'COMPLETED') as completed,
                       count(*) filter (where d.state = 'CANCELLED') as cancelled,
                       count(*) filter (where d.state = 'DISPUTED') as disputed,
                       min(d.dispute_raised_at) filter (where d.state = 'DISPUTED') as oldest_dispute
                from deals d
                """, (row, n) -> new Counts(
                        new UserCounts(row.getLong("brands") + row.getLong("creators"), row.getLong("brands"), row.getLong("creators")),
                        new CampaignCounts(row.getLong("open_campaigns"), row.getLong("draft_campaigns")),
                        row.getLong("signed"),
                        new DealStateCounts(row.getLong("negotiating"), row.getLong("active"), row.getLong("in_review"),
                                row.getLong("completed"), row.getLong("cancelled"), row.getLong("disputed")),
                        row.getTimestamp("oldest_dispute"))));
        LocalDate today = CampaignRules.today(clock);
        long oldestDays = counts.oldestDispute() == null ? 0 : Math.max(0, ChronoUnit.DAYS.between(
                LocalDate.ofInstant(counts.oldestDispute().toInstant(), CampaignRules.BAGHDAD), today));
        List<AdminUserRow> toReview = users.list(null, null, StatusFilter.NEEDS_REVIEW, 1, AdminUsersService.MAX_PAGE_SIZE).items();
        return new OverviewView(counts.users(), counts.campaigns(), counts.signedContracts(), pilotGate,
                new DisputeCounts(counts.deals().disputed(), oldestDays), counts.deals(), deals.disputesWaiting(), toReview);
    }
}
