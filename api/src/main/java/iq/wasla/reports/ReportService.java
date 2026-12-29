package iq.wasla.reports;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import iq.wasla.campaigns.CampaignReportReads;
import iq.wasla.campaigns.CampaignRules;
import iq.wasla.campaigns.CampaignState;
import iq.wasla.campaigns.CampaignView;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;
import iq.wasla.profiles.BrandProfileService;
import iq.wasla.profiles.BrandRefView;
import iq.wasla.profiles.CreatorProfileService;
import iq.wasla.profiles.CreatorRefView;
import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;
import iq.wasla.reports.ReportViews.BrandReportCampaignRow;
import iq.wasla.reports.ReportViews.BrandReportCreatorRow;
import iq.wasla.reports.ReportViews.BrandReportSummary;
import iq.wasla.reports.ReportViews.BrandReportTotals;
import iq.wasla.reports.ReportViews.BrandReportView;
import iq.wasla.reports.ReportViews.CampaignReportFunnel;
import iq.wasla.reports.ReportViews.CreatorReportFollowers;
import iq.wasla.stats.SocialAccountViews.FollowerPointView;
import iq.wasla.stats.SocialAccounts;
import iq.wasla.reports.ReportViews.CampaignReportPaymentRow;
import iq.wasla.reports.ReportViews.CampaignReportPostRow;
import iq.wasla.reports.ReportViews.CampaignReportSummary;
import iq.wasla.reports.ReportViews.CampaignReportView;
import iq.wasla.reports.ReportViews.CreatorReportBrandRow;
import iq.wasla.reports.ReportViews.CreatorReportPostRow;
import iq.wasla.reports.ReportViews.CreatorReportSummary;
import iq.wasla.reports.ReportViews.CreatorReportTotals;
import iq.wasla.reports.ReportViews.CreatorReportView;
import iq.wasla.reports.ReportViews.ReportMonthAmount;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * THE-39 RP-01, RP-02, RP-09 to RP-11, FR-03, FR-25: the brand's, the creator's and one campaign's report.
 * Everything is read as the signed-in user, so row-level security already keeps it to their own;
 * the queries name the profile as well. A deal counts once its terms are signed, whatever its
 * state now. Money is what the payment rows say: confirmed in the month of {@code confirmed_at}.
 * A post's numbers are those of its latest row in {@code post_stats} (RP-09 to RP-11).
 */
@Service
class ReportService {

    private static final String ZONE = "'" + "Asia/Baghdad" + "'";
    private static final String IN_RANGE = " >= :from and %1$s < :to";

    /** The deals a report is about: {@code %s} is the caller's column on deals. */
    private static final String SCOPE = """
            d.%s = :me and d.locked_version is not null
              and (cast(:campaign as uuid) is null or d.campaign_id = cast(:campaign as uuid))
              and (cast(:platform as text) is null
                   or exists (select 1 from deliverables y where y.deal_id = d.id and y.platform = :platform))
            """;

    private static final String CONFIRMED_BY_MONTH = """
            select to_char(p.confirmed_at at time zone %s, 'YYYY-MM') as month, sum(p.amount) as amount
            from payments p join deals d on d.id = p.deal_id
            where %s and p.state = 'CONFIRMED' and p.confirmed_at %s
            group by 1
            """;

    /** The latest row of a post's numbers, or its reason; {@code %s} is the deliverable's alias. */
    private static final String LATEST_NUMBERS = """
            left join lateral (select s.views, s.likes, s.comments, s.read_at, s.unavailable from post_stats s
                               where s.deliverable_id = %s.id order by s.day desc limit 1) s on true
            """;

    private record BrandDeal(UUID campaignId, String title, CampaignState campaignState, UUID creatorId, String keptName,
            long revisionsUsed, boolean started, boolean completed, long spend, long confirmed, long postsTotal,
            long postsApproved, long delivered, long onTime, long views, long interactions, long measured) {
    }

    /** Sums over posts that have numbers. */
    private record Reach(long views, long interactions, long measured) {

        Long viewsOrNull() {
            return measured == 0 ? null : views;
        }

        Long interactionsOrNull() {
            return measured == 0 ? null : interactions;
        }

        Double engagement() {
            return ReportService.engagement(interactions, views);
        }

        Long costPerThousand(long spend) {
            return views <= 0 ? null : Math.round(spend * 1000.0 / views);
        }
    }

    private record CreatorDeal(UUID brandId, String keptName, long price, boolean started, boolean completed,
            long delivered, long onTime, long earned, long confirmed, long owed, long overdue, long paid, long paidOnTime,
            long waitDays, long lateDays) {
    }

    private record CampaignDeal(UUID creatorId, String keptName, long price, Instant startedAt, long confirmed,
            long paidOnTime, long paymentsTotal, long postsApproved, LocalDate lastDue, long views, long interactions,
            long measured, Instant lastRead) {
    }

    /** {@code usualViews} and {@code connected} are read for the creator's report only. */
    private record Post(UUID id, UUID otherId, String keptName, String title, DeliverableFormat type, Platform platform,
            Instant submittedAt, String postUrl, Long views, Long likes, Long comments, PostUnavailable unavailable,
            Long usualViews, boolean connected) {

        Double engagement() {
            return views == null ? null : ReportService.engagement(likes + comments, views);
        }
    }

    private final BrandProfileService brands;
    private final CreatorProfileService creators;
    private final CampaignReportReads campaigns;
    private final SocialAccounts socialAccounts;
    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;

    ReportService(BrandProfileService brands, CreatorProfileService creators, CampaignReportReads campaigns,
            SocialAccounts socialAccounts, NamedParameterJdbcTemplate jdbc, TransactionTemplate tx, Clock clock) {
        this.brands = brands;
        this.creators = creators;
        this.campaigns = campaigns;
        this.socialAccounts = socialAccounts;
        this.jdbc = jdbc;
        this.tx = tx;
        this.clock = clock;
    }

    BrandReportView brand(String period, String from, String to, String campaignId, String platform) {
        ReportRange range = ReportRange.resolve(period, from, to, CampaignRules.today(clock));
        MapSqlParameterSource params = params(range)
                .addValue("campaign", uuid(campaignId, "campaignId"), Types.VARCHAR)
                .addValue("platform", platform(platform), Types.VARCHAR);
        String scope = SCOPE.formatted("brand_profile_id");
        record Loaded(List<BrandDeal> deals, Map<String, Long> months) {
        }
        Loaded loaded = tx.execute(s -> {
            params.addValue("me", myProfile("brand_profiles"));
            List<BrandDeal> deals = jdbc.query("""
                    select d.campaign_id, c.title, c.state as campaign_state, d.creator_profile_id, d.kept_creator_name,
                           d.revisions_used,
                           coalesce(d.started_at %1$s, false) as started,
                           coalesce(d.state = 'COMPLETED' and d.completed_at %2$s, false) as completed,
                           p.spend, p.confirmed, x.total, x.approved, x.delivered, x.on_time,
                           x.views, x.interactions, x.measured
                    from deals d
                    join campaigns c on c.id = d.campaign_id
                    cross join lateral (
                        select coalesce(sum(p.amount) filter (where p.state = 'CONFIRMED' and p.confirmed_at %3$s), 0) as spend,
                               count(*) filter (where p.state = 'CONFIRMED' and p.confirmed_at %3$s) as confirmed
                        from payments p where p.deal_id = d.id) p
                    cross join lateral (
                        select count(*) as total,
                               count(*) filter (where x.state = 'APPROVED' and x.approved_at %4$s) as approved,
                               count(*) filter (where x.submitted_at %5$s) as delivered,
                               count(*) filter (where x.submitted_at %5$s
                                                and (x.submitted_at at time zone %6$s)::date <= x.due_date) as on_time,
                               coalesce(sum(s.views) filter (where x.state = 'APPROVED' and x.approved_at %4$s), 0) as views,
                               coalesce(sum(s.likes + s.comments)
                                        filter (where x.state = 'APPROVED' and x.approved_at %4$s), 0) as interactions,
                               count(s.views) filter (where x.state = 'APPROVED' and x.approved_at %4$s) as measured
                        from deliverables x
                        %8$s
                        where x.deal_id = d.id and (cast(:platform as text) is null or x.platform = :platform)) x
                    where %7$s
                    """.formatted(in("d.started_at"), in("d.completed_at"), in("p.confirmed_at"), in("x.approved_at"),
                            in("x.submitted_at"), ZONE, scope, LATEST_NUMBERS.formatted("x")),
                    params, (row, n) -> new BrandDeal(row.getObject("campaign_id", UUID.class), row.getString("title"),
                            CampaignState.valueOf(row.getString("campaign_state")),
                            row.getObject("creator_profile_id", UUID.class), row.getString("kept_creator_name"),
                            row.getLong("revisions_used"), row.getBoolean("started"), row.getBoolean("completed"),
                            row.getLong("spend"), row.getLong("confirmed"), row.getLong("total"), row.getLong("approved"),
                            row.getLong("delivered"), row.getLong("on_time"), row.getLong("views"),
                            row.getLong("interactions"), row.getLong("measured")));
            return new Loaded(deals, confirmedByMonth(scope, params));
        });
        List<BrandDeal> deals = loaded.deals();
        Map<UUID, CreatorRefView> refs = creators.refs(deals.stream().map(BrandDeal::creatorId).collect(Collectors.toSet()));

        List<BrandReportCampaignRow> byCampaign = groups(deals, BrandDeal::campaignId).values().stream()
                .map(rows -> {
                    Reach reach = reach(rows);
                    long spend = sum(rows, BrandDeal::spend);
                    return new BrandReportCampaignRow(rows.getFirst().campaignId(), rows.getFirst().title(),
                            rows.getFirst().campaignState(), distinct(rows, BrandDeal::creatorId),
                            sum(rows, BrandDeal::postsApproved), sum(rows, BrandDeal::postsTotal), spend,
                            reach.viewsOrNull(), reach.engagement(), reach.costPerThousand(spend));
                })
                .sorted(Comparator.comparingLong(BrandReportCampaignRow::spend).reversed()
                        .thenComparing(BrandReportCampaignRow::title).thenComparing(BrandReportCampaignRow::campaignId))
                .toList();
        List<BrandReportCreatorRow> byCreator = groups(deals, BrandDeal::creatorId).values().stream()
                .map(rows -> {
                    Reach reach = reach(rows);
                    long paid = sum(rows, BrandDeal::spend);
                    return new BrandReportCreatorRow(shown(refs.get(rows.getFirst().creatorId()), rows.getFirst().keptName()),
                            rows.size(), paid, sum(rows, BrandDeal::onTime), sum(rows, BrandDeal::delivered),
                            sum(rows, BrandDeal::revisionsUsed), reach.viewsOrNull(), reach.engagement(),
                            reach.costPerThousand(paid));
                })
                .sorted(Comparator.comparingLong(BrandReportCreatorRow::paid).reversed()
                        .thenComparing(row -> row.creator().displayName()).thenComparing(row -> row.creator().id()))
                .toList();
        Reach reach = reach(deals);
        long spend = sum(deals, BrandDeal::spend);
        BrandReportTotals totals = new BrandReportTotals(distinct(deals, BrandDeal::creatorId),
                sum(deals, BrandDeal::postsApproved), sum(deals, BrandDeal::postsTotal), spend, reach.viewsOrNull(),
                reach.engagement(), reach.costPerThousand(spend));
        return new BrandReportView(range.view(),
                new BrandReportSummary(totals.spend(), sum(deals, BrandDeal::confirmed),
                        deals.stream().filter(BrandDeal::completed).count(), deals.stream().filter(BrandDeal::started).count(),
                        totals.postsApproved(), totals.views(), totals.costPerThousandViews(), totals.engagement()),
                months(range, loaded.months()), byCampaign, totals, byCreator);
    }

    CreatorReportView creator(String period, String from, String to, String platform) {
        LocalDate today = CampaignRules.today(clock);
        ReportRange range = ReportRange.resolve(period, from, to, today);
        MapSqlParameterSource params = params(range).addValue("today", today)
                .addValue("campaign", null, Types.VARCHAR)
                .addValue("platform", platform(platform), Types.VARCHAR);
        String scope = SCOPE.formatted("creator_profile_id");
        record Loaded(List<CreatorDeal> deals, Map<String, Long> months, List<Post> posts,
                Map<Platform, List<FollowerPointView>> followers) {
        }
        Platform only = Platform.parse(platform == null ? "" : platform.strip()).orElse(null);
        Loaded loaded = tx.execute(s -> {
            UUID me = myProfile("creator_profiles");
            params.addValue("me", me);
            List<CreatorDeal> deals = jdbc.query("""
                    select d.brand_profile_id, d.kept_brand_name, t.price,
                           coalesce(d.started_at %1$s, false) as started,
                           coalesce(d.state = 'COMPLETED' and d.completed_at %2$s, false) as completed,
                           x.delivered, x.on_time, p.earned, p.confirmed, p.owed, p.overdue, p.paid, p.paid_on_time,
                           p.wait_days, p.late_days
                    from deals d
                    join contract_terms t on t.deal_id = d.id and t.version = d.locked_version
                    cross join lateral (
                        select count(*) filter (where x.platform_ok and x.submitted_at %3$s) as delivered,
                               count(*) filter (where x.platform_ok and x.submitted_at %3$s
                                                and (x.submitted_at at time zone %4$s)::date <= x.due_date) as on_time,
                               max((x.approved_at at time zone %4$s)::date) as last_approved
                        from (select x.*, (cast(:platform as text) is null or x.platform = :platform) as platform_ok
                              from deliverables x where x.deal_id = d.id) x) x
                    cross join lateral (
                        select coalesce(sum(p.amount) filter (where p.state = 'CONFIRMED' and p.confirmed_at %5$s), 0) as earned,
                               count(*) filter (where p.state = 'CONFIRMED' and p.confirmed_at %5$s) as confirmed,
                               coalesce(sum(p.amount) filter (where p.state <> 'CONFIRMED' and p.closed_by_admin_at is null), 0) as owed,
                               coalesce(sum(p.amount) filter (where p.state = 'PENDING' and p.closed_by_admin_at is null
                                                              and p.due_date < :today), 0) as overdue,
                               count(*) filter (where p.paid_in_range) as paid,
                               count(*) filter (where p.paid_in_range and p.paid_day <= p.due_date) as paid_on_time,
                               coalesce(sum(greatest(p.paid_day - case p.due_trigger
                                       when 'ON_START' then (d.started_at at time zone %4$s)::date
                                       when 'AFTER_APPROVAL' then coalesce(x.last_approved, p.due_date)
                                       else p.due_date end, 0)) filter (where p.paid_in_range), 0) as wait_days,
                               coalesce(sum(greatest(p.paid_day - p.due_date, 0)) filter (where p.paid_in_range), 0) as late_days
                        from (select p.*, (p.marked_paid_at at time zone %4$s)::date as paid_day,
                                     coalesce(p.closed_by_admin_at is null and p.marked_paid_at %6$s, false) as paid_in_range
                              from payments p where p.deal_id = d.id) p) p
                    where %7$s
                    """.formatted(in("d.started_at"), in("d.completed_at"), in("x.submitted_at"), ZONE, in("p.confirmed_at"),
                            in("p.marked_paid_at"), scope),
                    params, (row, n) -> new CreatorDeal(row.getObject("brand_profile_id", UUID.class),
                            row.getString("kept_brand_name"), row.getLong("price"), row.getBoolean("started"),
                            row.getBoolean("completed"), row.getLong("delivered"), row.getLong("on_time"),
                            row.getLong("earned"), row.getLong("confirmed"), row.getLong("owed"), row.getLong("overdue"),
                            row.getLong("paid"), row.getLong("paid_on_time"), row.getLong("wait_days"),
                            row.getLong("late_days")));
            List<Post> posts = jdbc.query("""
                    select x.id, d.brand_profile_id as other, d.kept_brand_name as kept_name, x.title, x.type, x.platform,
                           x.submitted_at, x.post_url, s.views, s.likes, s.comments, s.unavailable,
                           a.avg_views as usual_views, a.id is not null as connected
                    from deliverables x join deals d on d.id = x.deal_id
                    %s
                    left join social_accounts a on a.creator_profile_id = d.creator_profile_id and a.platform = x.platform
                                                   and a.status = 'CONNECTED'
                    where %s and (cast(:platform as text) is null or x.platform = :platform) and x.submitted_at %s
                    order by x.submitted_at desc, x.id
                    """.formatted(LATEST_NUMBERS.formatted("x"), scope, in("x.submitted_at")), params, ReportService::post);
            return new Loaded(deals, confirmedByMonth(scope, params), posts,
                    socialAccounts.followersByMonth(me, range.from(), range.to()));
        });
        List<CreatorDeal> deals = loaded.deals();
        Map<UUID, BrandRefView> refs = brands.refs(deals.stream().map(CreatorDeal::brandId).collect(Collectors.toSet()));

        List<CreatorReportBrandRow> byBrand = groups(deals, CreatorDeal::brandId).values().stream()
                .map(rows -> new CreatorReportBrandRow(shown(refs.get(rows.getFirst().brandId()), rows.getFirst().keptName()),
                        rows.size(), sum(rows, CreatorDeal::price), sum(rows, CreatorDeal::earned),
                        sum(rows, CreatorDeal::owed), sum(rows, CreatorDeal::paidOnTime), sum(rows, CreatorDeal::paid)))
                .sorted(Comparator.comparingLong(CreatorReportBrandRow::agreed).reversed()
                        .thenComparing(row -> row.brand().name()).thenComparing(row -> row.brand().id()))
                .toList();
        CreatorReportTotals totals = new CreatorReportTotals(deals.size(), sum(deals, CreatorDeal::price),
                sum(deals, CreatorDeal::earned), sum(deals, CreatorDeal::owed), sum(deals, CreatorDeal::paidOnTime),
                sum(deals, CreatorDeal::paid));
        List<CreatorDeal> started = deals.stream().filter(CreatorDeal::started).toList();
        long paid = totals.paymentsPaid();
        CreatorReportSummary summary = new CreatorReportSummary(totals.confirmed(), sum(deals, CreatorDeal::confirmed),
                totals.stillOwed(), sum(deals, CreatorDeal::overdue), deals.stream().filter(CreatorDeal::completed).count(),
                started.size(), distinct(started, CreatorDeal::brandId), sum(deals, CreatorDeal::onTime),
                sum(deals, CreatorDeal::delivered), paid == 0 ? null : Math.round((double) sum(deals, CreatorDeal::waitDays) / paid),
                paid == 0 ? 0 : Math.round((double) sum(deals, CreatorDeal::lateDays) / paid));
        List<CreatorReportPostRow> posts = loaded.posts().stream()
                .map(post -> new CreatorReportPostRow(post.id(), post.title(), post.type(), post.platform(),
                        shown(refs.get(post.otherId()), post.keptName()), post.submittedAt(), post.views(),
                        post.engagement(), againstUsual(post.views(), post.usualViews()), !post.connected(),
                        post.unavailable()))
                .toList();
        List<CreatorReportFollowers> followers = loaded.followers().entrySet().stream()
                .filter(entry -> only == null || entry.getKey() == only)
                .map(entry -> new CreatorReportFollowers(entry.getKey(), entry.getValue(),
                        entry.getValue().getLast().followers() - entry.getValue().getFirst().followers()))
                .toList();
        return new CreatorReportView(range.view(), summary, months(range, loaded.months()), followers, byBrand, totals, posts);
    }

    /** The whole life of one of the brand's own campaigns; anyone else's answers 404 (FR-03). */
    CampaignReportView campaign(String id) {
        UUID campaignId = Optional.ofNullable(parse(id)).orElseThrow(CampaignReportReads::notFound);
        MapSqlParameterSource params = new MapSqlParameterSource("campaign", campaignId);
        record Loaded(CampaignView campaign, long applications, long withAccount, long shortlisted, List<CampaignDeal> deals,
                List<Post> posts, List<Long> viewsByDay, Long brandCost) {
        }
        Loaded loaded = tx.execute(s -> {
            UUID me = myProfile("brand_profiles");
            CampaignView campaign = campaigns.ownedBy(me, campaignId).orElseThrow(CampaignReportReads::notFound);
            long[] applications = jdbc.queryForObject("""
                    select count(*) filter (where a.state in ('APPLIED', 'SHORTLISTED', 'ACCEPTED', 'REJECTED')) as applications,
                           count(*) filter (where a.state in ('APPLIED', 'SHORTLISTED', 'ACCEPTED', 'REJECTED')
                               and exists (select 1 from social_accounts sa
                                           where sa.creator_profile_id = a.creator_profile_id and sa.status = 'CONNECTED')) as with_account,
                           count(*) filter (where a.state = 'SHORTLISTED') as shortlisted
                    from applications a where a.campaign_id = :campaign
                    """, params, (row, n) -> new long[] {row.getLong("applications"), row.getLong("with_account"),
                            row.getLong("shortlisted")});
            List<CampaignDeal> deals = jdbc.query("""
                    select d.creator_profile_id, d.kept_creator_name, t.price, d.started_at,
                           p.confirmed, p.paid_on_time, p.total, x.approved, x.last_due,
                           x.views, x.interactions, x.measured, x.last_read
                    from deals d
                    join contract_terms t on t.deal_id = d.id and t.version = d.locked_version
                    cross join lateral (
                        select coalesce(sum(p.amount) filter (where p.state = 'CONFIRMED'), 0) as confirmed,
                               count(*) filter (where p.marked_paid_at is not null and p.closed_by_admin_at is null
                                                and (p.marked_paid_at at time zone %1$s)::date <= p.due_date) as paid_on_time,
                               count(*) as total
                        from payments p where p.deal_id = d.id) p
                    cross join lateral (
                        select count(*) filter (where x.state = 'APPROVED') as approved, max(x.due_date) as last_due,
                               coalesce(sum(s.views), 0) as views, coalesce(sum(s.likes + s.comments), 0) as interactions,
                               count(s.views) as measured, max(s.read_at) filter (where s.views is not null) as last_read
                        from deliverables x
                        %2$s
                        where x.deal_id = d.id) x
                    where d.campaign_id = :campaign and d.locked_version is not null
                    order by d.started_at, d.created_at, d.id
                    """.formatted(ZONE, LATEST_NUMBERS.formatted("x")), params, (row, n) -> new CampaignDeal(
                            row.getObject("creator_profile_id", UUID.class), row.getString("kept_creator_name"),
                            row.getLong("price"), row.getTimestamp("started_at").toInstant(), row.getLong("confirmed"),
                            row.getLong("paid_on_time"), row.getLong("total"), row.getLong("approved"),
                            row.getObject("last_due", LocalDate.class), row.getLong("views"), row.getLong("interactions"),
                            row.getLong("measured"), instant(row.getTimestamp("last_read"))));
            List<Post> posts = jdbc.query("""
                    select x.id, d.creator_profile_id as other, d.kept_creator_name as kept_name, x.title, x.type, x.platform,
                           x.submitted_at, x.post_url, s.views, s.likes, s.comments, s.unavailable,
                           null::bigint as usual_views, false as connected
                    from deliverables x join deals d on d.id = x.deal_id
                    %s
                    where d.campaign_id = :campaign and d.locked_version is not null and x.submitted_at is not null
                    order by d.started_at, d.created_at, d.id, x.submitted_at, x.id
                    """.formatted(LATEST_NUMBERS.formatted("x")), params, ReportService::post);
            return new Loaded(campaign, applications[0], applications[1], applications[2], deals, posts,
                    viewsByDay(params), brandCostPerThousand(me));
        });
        List<CampaignDeal> deals = loaded.deals();
        CampaignView campaign = loaded.campaign();
        Map<UUID, CreatorRefView> refs = creators.refs(deals.stream().map(CampaignDeal::creatorId).collect(Collectors.toSet()));
        long postsApproved = sum(deals, CampaignDeal::postsApproved);
        LocalDate ranFrom = campaign.publishedAt() != null ? LocalDate.ofInstant(campaign.publishedAt(), CampaignRules.BAGHDAD)
                : deals.isEmpty() ? null : LocalDate.ofInstant(deals.getFirst().startedAt(), CampaignRules.BAGHDAD);
        LocalDate ranTo = deals.stream().map(CampaignDeal::lastDue).filter(Objects::nonNull).max(Comparator.naturalOrder())
                .orElse(campaign.contentDueDate());
        Reach reach = new Reach(sum(deals, CampaignDeal::views), sum(deals, CampaignDeal::interactions),
                sum(deals, CampaignDeal::measured));
        long spend = sum(deals, CampaignDeal::confirmed);
        return new CampaignReportView(campaign, distinct(deals, CampaignDeal::creatorId), ranFrom, ranTo,
                new CampaignReportSummary(spend, sum(deals, CampaignDeal::price), postsApproved, reach.viewsOrNull(),
                        reach.interactionsOrNull(), reach.engagement(), reach.costPerThousand(spend), loaded.brandCost()),
                loaded.viewsByDay(),
                new CampaignReportFunnel(loaded.applications(), loaded.withAccount(), loaded.shortlisted(), deals.size(),
                        postsApproved),
                loaded.posts().stream()
                        .map(post -> new CampaignReportPostRow(post.id(), shown(refs.get(post.otherId()), post.keptName()),
                                post.title(), post.type(), post.platform(), post.submittedAt(), post.postUrl(),
                                post.views(), post.likes(), post.comments(), post.engagement(), post.unavailable()))
                        .toList(),
                deals.stream()
                        .map(deal -> new CampaignReportPaymentRow(shown(refs.get(deal.creatorId()), deal.keptName()),
                                deal.price(), deal.confirmed(), deal.paidOnTime(), deal.paymentsTotal()))
                        .toList(),
                deals.stream().map(CampaignDeal::lastRead).filter(Objects::nonNull).max(Comparator.naturalOrder())
                        .orElse(null));
    }

    /**
     * Views gained on each of the 7 days after posting, all the campaign's posts together. Day n is
     * the read n Baghdad days after the post went up, less the read of the day before (nothing, for
     * day 1); a post without both reads is left out of that day.
     */
    private List<Long> viewsByDay(MapSqlParameterSource params) {
        long[] days = new long[7];
        jdbc.query("""
                select g.n, sum(greatest(g.views - g.before, 0)) as gained
                from (select s.day - (s.posted_at at time zone %1$s)::date as n, s.views,
                             case when s.day - (s.posted_at at time zone %1$s)::date = 1 then 0
                                  when lag(s.day) over post = s.day - 1 then lag(s.views) over post end as before
                      from post_stats s
                      join deliverables x on x.id = s.deliverable_id
                      join deals d on d.id = x.deal_id
                      where d.campaign_id = :campaign and d.locked_version is not null and s.unavailable is null
                      window post as (partition by s.deliverable_id order by s.day)) g
                where g.n between 1 and 7 and g.before is not null
                group by g.n
                """.formatted(ZONE), params, row -> {
                    days[row.getInt("n") - 1] = row.getLong("gained");
                });
        return java.util.Arrays.stream(days).boxed().toList();
    }

    /** The brand's confirmed spend over the views of its approved posts, all campaigns and all time. */
    private Long brandCostPerThousand(UUID brandProfileId) {
        return jdbc.queryForObject("""
                select (select coalesce(sum(p.amount), 0) from payments p join deals d on d.id = p.deal_id
                        where d.brand_profile_id = :me and d.locked_version is not null and p.state = 'CONFIRMED') as spend,
                       (select coalesce(sum(s.views), 0) from deliverables x join deals d on d.id = x.deal_id
                        %s
                        where d.brand_profile_id = :me and d.locked_version is not null and x.state = 'APPROVED') as views
                """.formatted(LATEST_NUMBERS.formatted("x")), Map.of("me", brandProfileId),
                (row, n) -> new Reach(row.getLong("views"), 0, 0).costPerThousand(row.getLong("spend")));
    }

    private Map<String, Long> confirmedByMonth(String scope, MapSqlParameterSource params) {
        Map<String, Long> months = new HashMap<>();
        jdbc.query(CONFIRMED_BY_MONTH.formatted(ZONE, scope, in("p.confirmed_at")), params,
                row -> {
                    months.put(row.getString("month"), row.getLong("amount"));
                });
        return months;
    }

    /** The caller's own profile, read as the caller. */
    private UUID myProfile(String table) {
        return jdbc.queryForList("select id from " + table + " where user_id = :user",
                Map.of("user", CurrentUser.id()), UUID.class).stream().findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "forbidden", "No profile for this account"));
    }

    private static Post post(java.sql.ResultSet row, int n) throws java.sql.SQLException {
        Timestamp submitted = row.getTimestamp("submitted_at");
        String unavailable = row.getString("unavailable");
        return new Post(row.getObject("id", UUID.class), row.getObject("other", UUID.class), row.getString("kept_name"),
                row.getString("title"), DeliverableFormat.valueOf(row.getString("type")),
                Platform.valueOf(row.getString("platform")), submitted.toInstant(), row.getString("post_url"),
                row.getObject("views", Long.class), row.getObject("likes", Long.class), row.getObject("comments", Long.class),
                unavailable == null ? null : PostUnavailable.valueOf(unavailable), row.getObject("usual_views", Long.class),
                row.getBoolean("connected"));
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    private static Reach reach(List<BrandDeal> deals) {
        return new Reach(sum(deals, BrandDeal::views), sum(deals, BrandDeal::interactions), sum(deals, BrandDeal::measured));
    }

    /** Likes plus comments over views, in percent to one decimal; null without views. */
    static Double engagement(long interactions, long views) {
        return views <= 0 ? null : Math.round(interactions * 1000.0 / views) / 10.0;
    }

    /** Percent above (+) or below (-) the creator's usual views; null when either is unknown. */
    static Long againstUsual(Long views, Long usualViews) {
        return views == null || usualViews == null || usualViews <= 0 ? null
                : Math.round((views.doubleValue() / usualViews - 1) * 100);
    }

    static MapSqlParameterSource params(ReportRange range) {
        return new MapSqlParameterSource().addValue("from", range.start()).addValue("to", range.end());
    }

    /** {@code column >= :from and column < :to}, to follow the column's name. */
    static String in(String column) {
        return IN_RANGE.formatted(column);
    }

    static List<ReportMonthAmount> months(ReportRange range, Map<String, Long> amounts) {
        return range.months().stream().map(month -> new ReportMonthAmount(month, amounts.getOrDefault(month, 0L))).toList();
    }

    /** As a deal shows a deleted account: under the name it kept (V032). */
    private static CreatorRefView shown(CreatorRefView creator, String keptName) {
        return creator != null && creator.deleted() && keptName != null ? creator.withName(keptName) : creator;
    }

    private static BrandRefView shown(BrandRefView brand, String keptName) {
        return brand != null && brand.deleted() && keptName != null ? brand.withName(keptName) : brand;
    }

    private static String platform(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        return Platform.parse(json.strip()).map(Platform::name)
                .orElseThrow(() -> ApiException.invalidField("platform", "Choose instagram, tiktok or youtube"));
    }

    private static String uuid(String value, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        UUID parsed = parse(value);
        if (parsed == null) {
            throw ApiException.invalidField(field, "Not a valid id");
        }
        return parsed.toString();
    }

    private static UUID parse(String id) {
        try {
            return UUID.fromString(id.strip());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static <T, K> Map<K, List<T>> groups(List<T> rows, java.util.function.Function<T, K> key) {
        return rows.stream().collect(Collectors.groupingBy(key, LinkedHashMap::new, Collectors.toList()));
    }

    private static <T> long sum(List<T> rows, java.util.function.ToLongFunction<T> value) {
        return rows.stream().mapToLong(value).sum();
    }

    private static <T> long distinct(List<T> rows, java.util.function.Function<T, ?> key) {
        return rows.stream().map(key).distinct().count();
    }
}
