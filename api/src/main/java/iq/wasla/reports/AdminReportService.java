package iq.wasla.reports;

import java.sql.Types;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import iq.wasla.campaigns.CampaignRules;
import iq.wasla.profiles.Platform;
import iq.wasla.reference.ReferenceData;
import iq.wasla.reports.ReportViews.AdminReportFunnel;
import iq.wasla.reports.ReportViews.AdminReportNicheRow;
import iq.wasla.reports.ReportViews.AdminReportPlatformRow;
import iq.wasla.reports.ReportViews.AdminReportReviewRow;
import iq.wasla.reports.ReportViews.AdminReportSummary;
import iq.wasla.reports.ReportViews.AdminReportView;
import iq.wasla.reports.ReportViews.ReportMonthCount;
import iq.wasla.stats.StatsRules;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * THE-39 RP-06, FR-03: how the pilot is going, counted from live rows as the signed-in admin, who
 * reads every account, campaign, deal and payment under row-level security. With a city, an account
 * counts when its profile is in that city, a campaign when its brand is, and a deal when either
 * side is.
 */
@Service
class AdminReportService {

    private static final String ZONE = "'Asia/Baghdad'";
    private static final List<String> DOCUMENT_KINDS = List.of("TRADE_LICENCE", "NATIONAL_ID");
    private static final long AVERAGE_STEP = 1_000;

    private static final String NO_CITY = "cast(:city as text) is null";
    private static final String BRAND_IN_CITY =
            "exists (select 1 from brand_profiles cb where cb.id = %s and cb.city_id = :city)";
    private static final String CREATOR_IN_CITY =
            "exists (select 1 from creator_profiles ck where ck.id = %s and ck.city_id = :city)";
    private static final String CAMPAIGN_IN_CITY = "(" + NO_CITY + " or " + BRAND_IN_CITY.formatted("c.brand_profile_id") + ")";
    private static final String DEAL_IN_CITY = "(" + NO_CITY + " or " + BRAND_IN_CITY.formatted("d.brand_profile_id")
            + " or " + CREATOR_IN_CITY.formatted("d.creator_profile_id") + ")";
    private static final String USER_IN_CITY = "(" + NO_CITY
            + " or exists (select 1 from brand_profiles cb where cb.user_id = u.id and cb.city_id = :city)"
            + " or exists (select 1 from creator_profiles ck where ck.user_id = u.id and ck.city_id = :city))";

    private record Counts(AdminReportSummary summary, long signed, long completed) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final ReferenceData reference;
    private final int pilotGate;
    private final TransactionTemplate tx;
    private final Clock clock;

    AdminReportService(NamedParameterJdbcTemplate jdbc, ReferenceData reference,
            @Value("${wasla.admin.pilot-gate}") int pilotGate, TransactionTemplate tx, Clock clock) {
        this.jdbc = jdbc;
        this.reference = reference;
        this.pilotGate = pilotGate;
        this.tx = tx;
        this.clock = clock;
    }

    AdminReportView report(String period, String from, String to, String cityId) {
        LocalDate today = CampaignRules.today(clock);
        ReportRange range = ReportRange.resolve(period, from, to, today);
        String city = cityId == null || cityId.isBlank() ? null : reference.requireCity(cityId.strip());
        MapSqlParameterSource params = ReportService.params(range).addValue("city", city, Types.VARCHAR)
                .addValue("today", today).addValue("freshSince", StatsRules.freshSince(today));
        return tx.execute(s -> {
            // A published campaign always has a first niche, so the niche rows add up to the funnel's first steps.
            List<AdminReportNicheRow> byNiche = byNiche(params);
            Counts counts = counts(params, city != null);
            AdminReportFunnel funnel = new AdminReportFunnel(
                    byNiche.stream().mapToLong(AdminReportNicheRow::campaigns).sum(),
                    byNiche.stream().mapToLong(AdminReportNicheRow::applications).sum(),
                    byNiche.stream().mapToLong(AdminReportNicheRow::deals).sum(),
                    counts.signed(), counts.completed());
            return new AdminReportView(range.view(), counts.summary(), newAccounts(range, params), funnel,
                    reviews(params), medianReviewHours(params), platformConnections(params), byNiche);
        });
    }

    /** Each table is read once: under row-level security every row read costs its policy's checks. */
    private Counts counts(MapSqlParameterSource params, boolean inCity) {
        return jdbc.queryForObject("""
                select (select count(*) from brand_profiles b join users u on u.id = b.user_id
                        where u.status <> 'DELETED' and (%1$s or b.city_id = :city)) as brands,
                       (select count(*) from creator_profiles k join users u on u.id = k.user_id
                        where u.status <> 'DELETED' and (%1$s or k.city_id = :city)) as creators,
                       (select count(*) from creator_profiles k join users u on u.id = k.user_id
                        where u.status <> 'DELETED' and k.verified and (%1$s or k.city_id = :city)) as verified_creators,
                       (select count(*) from brand_profiles b join users u on u.id = b.user_id
                        where u.status <> 'DELETED' and (%1$s or b.city_id = :city)
                          and (exists (select 1 from campaigns c where c.brand_profile_id = b.id and c.published_at %2$s)
                               or exists (select 1 from deals d where d.brand_profile_id = b.id and d.started_at %3$s))) as active_brands,
                       d.signed, d.completed, p.tracked, p.paid, p.paid_late
                from (select count(*) filter (where d.locked_version is not null and d.started_at %3$s) as signed,
                             count(*) filter (where d.state = 'COMPLETED' and d.completed_at %4$s) as completed
                      from deals d where %5$s) d,
                     (select coalesce(sum(p.amount) filter (where p.state = 'CONFIRMED' and p.confirmed_at %6$s), 0) as tracked,
                             count(*) filter (where p.closed_by_admin_at is null and p.marked_paid_at %7$s) as paid,
                             count(*) filter (where p.closed_by_admin_at is null and p.marked_paid_at %7$s
                                              and (p.marked_paid_at at time zone %8$s)::date > p.due_date) as paid_late
                      from payments p %9$s) p
                """.formatted(NO_CITY, ReportService.in("c.published_at"), ReportService.in("d.started_at"),
                        ReportService.in("d.completed_at"), DEAL_IN_CITY, ReportService.in("p.confirmed_at"),
                        ReportService.in("p.marked_paid_at"), ZONE,
                        inCity ? "join deals d on d.id = p.deal_id where " + DEAL_IN_CITY : ""),
                params, (row, n) -> {
                    long paid = row.getLong("paid");
                    return new Counts(
                            new AdminReportSummary(row.getLong("signed"), pilotGate, row.getLong("active_brands"),
                                    row.getLong("brands"), row.getLong("verified_creators"), row.getLong("creators"),
                                    row.getLong("tracked"),
                                    paid == 0 ? 0 : Math.round(100.0 * row.getLong("paid_late") / paid)),
                            row.getLong("signed"), row.getLong("completed"));
                });
    }

    private List<ReportMonthCount> newAccounts(ReportRange range, MapSqlParameterSource params) {
        Map<String, Long> counts = new HashMap<>();
        jdbc.query("""
                select to_char(u.created_at at time zone %s, 'YYYY-MM') as month, count(*) as count
                from users u
                where u.role in ('BRAND', 'CREATOR') and u.status <> 'DELETED' and u.created_at %s and %s
                group by 1
                """.formatted(ZONE, ReportService.in("u.created_at"), USER_IN_CITY), params,
                row -> {
                    counts.put(row.getString("month"), row.getLong("count"));
                });
        return range.months().stream().map(month -> new ReportMonthCount(month, counts.getOrDefault(month, 0L))).toList();
    }

    private List<AdminReportReviewRow> reviews(MapSqlParameterSource params) {
        Map<String, AdminReportReviewRow> rows = new HashMap<>();
        jdbc.query("""
                select a.kind, count(*) filter (where a.decision = 'PENDING') as waiting,
                       count(*) filter (where a.decision = 'APPROVED' and a.decided_at %1$s) as approved,
                       count(*) filter (where a.decision = 'REJECTED' and a.decided_at %1$s) as rejected
                from account_documents a join users u on u.id = a.user_id
                where u.status <> 'DELETED' and %2$s
                group by a.kind
                """.formatted(ReportService.in("a.decided_at"), USER_IN_CITY), params,
                row -> {
                    rows.put(row.getString("kind"), new AdminReportReviewRow(row.getString("kind"), row.getLong("waiting"),
                            row.getLong("approved"), row.getLong("rejected")));
                });
        return DOCUMENT_KINDS.stream().map(kind -> rows.getOrDefault(kind, new AdminReportReviewRow(kind, 0, 0, 0))).toList();
    }

    /** A row for every platform, as the accounts stand today. */
    private List<AdminReportPlatformRow> platformConnections(MapSqlParameterSource params) {
        Map<String, AdminReportPlatformRow> rows = new HashMap<>();
        jdbc.query("""
                select a.platform, count(*) filter (where a.status = 'CONNECTED') as connected,
                       count(*) filter (where a.status = 'CONNECTED'
                                        and (a.last_synced_at at time zone %1$s)::date < :freshSince) as stale,
                       count(*) filter (where (a.last_failure_at at time zone %1$s)::date = :today) as failures
                from social_accounts a
                where (%2$s or %3$s)
                group by a.platform
                """.formatted(ZONE, NO_CITY, CREATOR_IN_CITY.formatted("a.creator_profile_id")), params,
                row -> {
                    Platform platform = Platform.valueOf(row.getString("platform"));
                    rows.put(platform.name(), new AdminReportPlatformRow(platform, row.getLong("connected"),
                            row.getLong("stale"), row.getLong("failures")));
                });
        return Arrays.stream(Platform.values())
                .map(platform -> rows.getOrDefault(platform.name(), new AdminReportPlatformRow(platform, 0, 0, 0))).toList();
    }

    private Long medianReviewHours(MapSqlParameterSource params) {
        Double hours = jdbc.queryForObject("""
                select percentile_cont(0.5) within group (order by extract(epoch from a.decided_at - a.created_at)) / 3600
                from account_documents a join users u on u.id = a.user_id
                where u.status <> 'DELETED' and a.decision <> 'PENDING' and a.decided_at %s and %s
                """.formatted(ReportService.in("a.decided_at"), USER_IN_CITY), params, Double.class);
        return hours == null ? null : Math.round(hours);
    }

    private List<AdminReportNicheRow> byNiche(MapSqlParameterSource params) {
        List<AdminReportNicheRow> rows = jdbc.query("""
                with first_niche as materialized (select campaign_id, niche_id from campaign_niches where position = 0)
                select e.niche_id, sum(e.campaigns) as campaigns, sum(e.applications) as applications, sum(e.deals) as deals,
                       sum(e.price) as price, sum(e.disputes) as disputes
                from (
                    select n.niche_id, 1 as campaigns, 0 as applications, 0 as deals, 0::bigint as price, 0 as disputes
                    from campaigns c join first_niche n on n.campaign_id = c.id
                    where c.published_at %1$s and %2$s
                    union all
                    select n.niche_id, 0, 1, 0, 0, 0
                    from applications a join campaigns c on c.id = a.campaign_id join first_niche n on n.campaign_id = c.id
                    where a.origin = 'APPLICATION' and a.applied_at %3$s and %2$s
                    union all
                    select n.niche_id, 0, 0, 1, t.price, 0
                    from deals d join first_niche n on n.campaign_id = d.campaign_id
                    join contract_terms t on t.deal_id = d.id and t.version = d.current_version
                    where d.created_at %4$s and %5$s
                    union all
                    select n.niche_id, 0, 0, 0, 0, 1
                    from deal_disputes x join deals d on d.id = x.deal_id join first_niche n on n.campaign_id = d.campaign_id
                    where x.raised_at %6$s and %5$s
                ) e
                group by e.niche_id
                """.formatted(ReportService.in("c.published_at"), CAMPAIGN_IN_CITY, ReportService.in("a.applied_at"),
                        ReportService.in("d.created_at"), DEAL_IN_CITY, ReportService.in("x.raised_at")),
                params, (row, n) -> {
                    long deals = row.getLong("deals");
                    return new AdminReportNicheRow(row.getString("niche_id"), row.getLong("campaigns"),
                            row.getLong("applications"), deals,
                            deals == 0 ? null : Math.round((double) row.getLong("price") / deals / AVERAGE_STEP) * AVERAGE_STEP,
                            row.getLong("disputes"));
                });
        return rows.stream()
                .sorted(Comparator.comparingLong(AdminReportNicheRow::campaigns).reversed()
                        .thenComparing(AdminReportNicheRow::nicheId))
                .toList();
    }
}
