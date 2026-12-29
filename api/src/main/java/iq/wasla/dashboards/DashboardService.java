package iq.wasla.dashboards;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import iq.wasla.campaigns.BrandCampaignListView.BrandCampaignRowView;
import iq.wasla.campaigns.CampaignDashboardReads;
import iq.wasla.campaigns.CampaignListingView;
import iq.wasla.campaigns.CampaignRules;
import iq.wasla.campaigns.CampaignView;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.dashboards.DashboardViews.AttentionView;
import iq.wasla.dashboards.DashboardViews.BrandDashboardView;
import iq.wasla.dashboards.DashboardViews.BrandStats;
import iq.wasla.dashboards.DashboardViews.CreatorDashboardView;
import iq.wasla.dashboards.DashboardViews.CreatorStats;
import iq.wasla.deals.DealTermsReads;
import iq.wasla.deals.TermsChangeView;
import iq.wasla.files.FileView;
import iq.wasla.profiles.BrandProfileDtos.BrandProfileView;
import iq.wasla.profiles.BrandProfileService;
import iq.wasla.profiles.BrandRefView;
import iq.wasla.profiles.CreatorProfileService;
import iq.wasla.profiles.CreatorProfileView;
import iq.wasla.profiles.CreatorRefView;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * THE-38 N-06, N-07: the dashboards. Everything is counted from live rows as the signed-in user, so
 * row-level security already keeps it to their own (FR-03); the queries name the profile as well.
 * The attention list comes from the state of things, not from notices: reading a notice hides nothing.
 */
@Service
class DashboardService {

    static final int MAX_ATTENTION = 10;
    static final int NEWEST_CAMPAIGNS = 3;
    static final int SUGGESTED_CAMPAIGNS = 4;
    private static final int WEEK = 7;

    /** One attention row before the other side's name and picture are known. */
    private record Row(String kind, UUID id, UUID otherProfileId, UUID campaignId, String campaignTitle, UUID dealId,
            UUID paymentId, UUID deliverableId, UUID applicationId, String deliverableTitle, Long amount,
            LocalDate dueDate, Long days, Long count, Integer revisionsLeft, Long budgetMin, Long budgetMax) {

        AttentionView view(String actorName, FileView actorImage, List<TermsChangeView> changes) {
            return new AttentionView(kind + "-" + id, kind, actorName, actorImage, campaignId, campaignTitle, dealId,
                    paymentId, deliverableId, applicationId, deliverableTitle, amount, dueDate, days, count,
                    count == null ? null : 0L, revisionsLeft, budgetMin, budgetMax, changes);
        }
    }

    private final BrandProfileService brands;
    private final CreatorProfileService creators;
    private final CampaignDashboardReads campaigns;
    private final DealTermsReads terms;
    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;

    DashboardService(BrandProfileService brands, CreatorProfileService creators, CampaignDashboardReads campaigns,
            DealTermsReads terms, NamedParameterJdbcTemplate jdbc, TransactionTemplate tx, Clock clock) {
        this.brands = brands;
        this.creators = creators;
        this.campaigns = campaigns;
        this.terms = terms;
        this.jdbc = jdbc;
        this.tx = tx;
        this.clock = clock;
    }

    BrandDashboardView brand() {
        BrandProfileView brand = brands.mine(CurrentUser.id());
        LocalDate today = CampaignRules.today(clock);
        Map<String, Object> params = Map.of("me", brand.id(), "today", today, "week", today.plusDays(WEEK),
                "limit", MAX_ATTENTION);
        record Loaded(BrandStats stats, List<Row> rows, Map<UUID, List<TermsChangeView>> changes,
                List<BrandCampaignRowView> campaigns) {
        }
        Loaded loaded = tx.execute(s -> {
            BrandStats stats = jdbc.queryForObject("""
                    select (select count(*) from campaigns c where c.brand_profile_id = :me and c.state = 'OPEN') as open_campaigns,
                           (select count(*) from campaigns c where c.brand_profile_id = :me and c.state = 'OPEN'
                                and c.application_deadline between :today and :week) as closing,
                           (select count(*) from applications a join campaigns c on c.id = a.campaign_id
                            where c.brand_profile_id = :me and a.state in ('APPLIED', 'SHORTLISTED') and not a.seen_by_brand) as new_applicants,
                           (select count(*) from deals d where d.brand_profile_id = :me and d.state in ('ACTIVE', 'IN_REVIEW')) as active_deals,
                           (select count(*) from deals d where d.brand_profile_id = :me and d.state = 'IN_REVIEW') as in_review,
                           coalesce(sum(p.amount) filter (where p.state = 'PENDING'), 0) as owed,
                           coalesce(sum(p.amount) filter (where p.state = 'PENDING' and p.due_date < :today), 0) as overdue
                    from deals d join payments p on p.deal_id = d.id
                    where d.brand_profile_id = :me and d.state <> 'CANCELLED' and p.closed_by_admin_at is null
                    """, params, (row, n) -> new BrandStats(row.getLong("open_campaigns"), row.getLong("closing"),
                            row.getLong("new_applicants"), row.getLong("active_deals"), row.getLong("in_review"),
                            row.getLong("owed"), row.getLong("overdue")));
            // Most urgent first: work the creator waits on, then money that is late, then terms, then applicants.
            List<Row> rows = jdbc.query("""
                    (select 'review_deliverable' as kind, 1 as rank, x.id, d.creator_profile_id as other, d.campaign_id, c.title as campaign_title,
                            d.id as deal_id, null::uuid as payment_id, x.id as deliverable_id, null::uuid as application_id,
                            x.title as deliverable_title, null::bigint as amount, x.due_date, null::bigint as days, null::bigint as count,
                            greatest(t.revisions - d.revisions_used, 0) as revisions_left, null::bigint as budget_min, null::bigint as budget_max,
                            x.submitted_at as urgency
                     from deliverables x join deals d on d.id = x.deal_id join campaigns c on c.id = d.campaign_id
                     join contract_terms t on t.deal_id = d.id and t.version = d.locked_version
                     where d.brand_profile_id = :me and d.state in ('ACTIVE', 'IN_REVIEW') and x.state = 'SUBMITTED'
                     order by x.submitted_at, x.id limit :limit)
                    union all
                    (select 'payment_overdue', 2, p.id, d.creator_profile_id, d.campaign_id, c.title, d.id, p.id, null, null,
                            null, p.amount, p.due_date, (cast(:today as date) - p.due_date)::bigint, null, null, null, null, p.due_date::timestamptz
                     from payments p join deals d on d.id = p.deal_id join campaigns c on c.id = d.campaign_id
                     where d.brand_profile_id = :me and d.state in ('ACTIVE', 'IN_REVIEW') and p.state = 'PENDING' and p.due_date < :today
                     order by p.due_date, p.id limit :limit)
                    union all
                    (select 'terms_changed', 3, t.id, d.creator_profile_id, d.campaign_id, c.title, d.id, null, null, null,
                            null, null, null, null, null, null, null, null, t.created_at
                     from deals d join campaigns c on c.id = d.campaign_id
                     join contract_terms t on t.deal_id = d.id and t.version = d.current_version
                     where d.brand_profile_id = :me and d.state = 'NEGOTIATING' and t.edited_by = 'CREATOR' and t.accepted_by_brand_at is null
                     order by t.created_at, t.id limit :limit)
                    union all
                    (select 'new_applicants', 4, c.id, null, c.id, c.title, null, null, null, null,
                            null, null, c.application_deadline, (c.application_deadline - cast(:today as date))::bigint, count(*), null, null, null,
                            c.application_deadline::timestamptz
                     from applications a join campaigns c on c.id = a.campaign_id
                     where c.brand_profile_id = :me and c.state in ('OPEN', 'CLOSED') and a.state in ('APPLIED', 'SHORTLISTED') and not a.seen_by_brand
                     group by c.id order by c.application_deadline, c.id limit :limit)
                    order by rank, urgency, id limit :limit
                    """, params, DashboardService::row);
            return new Loaded(stats, rows, terms.newestChanges(dealsOf(rows, "terms_changed")),
                    campaigns.newestOfBrand(brand.id(), NEWEST_CAMPAIGNS));
        });
        Map<UUID, CreatorRefView> others = creators.refs(others(loaded.rows()));
        List<AttentionView> attention = loaded.rows().stream().map(row -> {
            CreatorRefView other = row.otherProfileId() == null ? null : others.get(row.otherProfileId());
            return row.view(other == null ? null : other.displayName(), other == null ? null : other.photo(),
                    row.dealId() == null ? List.of() : loaded.changes().getOrDefault(row.dealId(), List.of()));
        }).toList();
        return new BrandDashboardView(brand, loaded.stats(), attention, loaded.campaigns());
    }

    CreatorDashboardView creator() {
        CreatorProfileView profile = creators.mine();
        UUID me = profile.profile().id();
        LocalDate today = CampaignRules.today(clock);
        Map<String, Object> params = Map.of("me", me, "today", today, "week", today.plusDays(WEEK),
                "limit", MAX_ATTENTION);
        record Counts(long waiting, long shortlisted, long invitations, UUID invitationBrand, long activeDeals,
                long dueThisWeek, long owed, long markedPaid) {
        }
        record Loaded(Counts counts, List<Row> rows, Map<UUID, List<TermsChangeView>> changes, List<CampaignView> suggested) {
        }
        Loaded loaded = tx.execute(s -> {
            Counts counts = jdbc.queryForObject("""
                    select (select count(*) from applications a where a.creator_profile_id = :me and a.state in ('APPLIED', 'SHORTLISTED')) as waiting,
                           (select count(*) from applications a where a.creator_profile_id = :me and a.state = 'SHORTLISTED') as shortlisted,
                           (select count(*) from applications a join campaigns c on c.id = a.campaign_id
                            where a.creator_profile_id = :me and a.state = 'INVITED' and c.state = 'OPEN') as invitations,
                           (select c.brand_profile_id from applications a join campaigns c on c.id = a.campaign_id
                            where a.creator_profile_id = :me and a.state = 'INVITED' and c.state = 'OPEN'
                            order by a.created_at desc, a.id limit 1) as invitation_brand,
                           (select count(*) from deals d where d.creator_profile_id = :me and d.state in ('ACTIVE', 'IN_REVIEW')) as active_deals,
                           (select count(*) from deliverables x join deals d on d.id = x.deal_id
                            where d.creator_profile_id = :me and d.state in ('ACTIVE', 'IN_REVIEW')
                              and x.state in ('TODO', 'CHANGES_REQUESTED') and x.due_date <= :week) as due_this_week,
                           coalesce(sum(p.amount) filter (where p.state <> 'CONFIRMED'), 0) as owed,
                           coalesce(sum(p.amount) filter (where p.state = 'MARKED_PAID'), 0) as marked_paid
                    from deals d join payments p on p.deal_id = d.id
                    where d.creator_profile_id = :me and d.state <> 'CANCELLED' and p.closed_by_admin_at is null
                    """, params, (row, n) -> new Counts(row.getLong("waiting"), row.getLong("shortlisted"),
                            row.getLong("invitations"), row.getObject("invitation_brand", UUID.class),
                            row.getLong("active_deals"), row.getLong("due_this_week"), row.getLong("owed"),
                            row.getLong("marked_paid")));
            // Most urgent first: money to confirm, work by its due date, terms to read, then invitations.
            List<Row> rows = jdbc.query("""
                    (select 'confirm_payment' as kind, 1 as rank, p.id, d.brand_profile_id as other, d.campaign_id, c.title as campaign_title,
                            d.id as deal_id, p.id as payment_id, null::uuid as deliverable_id, null::uuid as application_id,
                            null::text as deliverable_title, p.amount, p.due_date, null::bigint as days, null::bigint as count,
                            null::integer as revisions_left, null::bigint as budget_min, null::bigint as budget_max,
                            p.marked_paid_at as urgency
                     from payments p join deals d on d.id = p.deal_id join campaigns c on c.id = d.campaign_id
                     where d.creator_profile_id = :me and d.state in ('ACTIVE', 'IN_REVIEW') and p.state = 'MARKED_PAID'
                     order by p.marked_paid_at, p.id limit :limit)
                    union all
                    (select case x.state when 'TODO' then 'deliverable_due' else 'changes_requested' end, 2, x.id, d.brand_profile_id,
                            d.campaign_id, c.title, d.id, null, x.id, null, x.title, null, x.due_date, (x.due_date - cast(:today as date))::bigint,
                            null, null, null, null, x.due_date::timestamptz
                     from deliverables x join deals d on d.id = x.deal_id join campaigns c on c.id = d.campaign_id
                     where d.creator_profile_id = :me and d.state in ('ACTIVE', 'IN_REVIEW') and x.state in ('TODO', 'CHANGES_REQUESTED')
                     order by x.due_date, x.id limit :limit)
                    union all
                    (select 'terms_changed', 3, t.id, d.brand_profile_id, d.campaign_id, c.title, d.id, null, null, null,
                            null, null, null, null, null, null, null, null, t.created_at
                     from deals d join campaigns c on c.id = d.campaign_id
                     join contract_terms t on t.deal_id = d.id and t.version = d.current_version
                     where d.creator_profile_id = :me and d.state = 'NEGOTIATING' and t.edited_by = 'BRAND' and t.accepted_by_creator_at is null
                     order by t.created_at, t.id limit :limit)
                    union all
                    (select 'invitation', 4, a.id, c.brand_profile_id, c.id, c.title, null, null, null, a.id,
                            null, null, c.application_deadline, (c.application_deadline - cast(:today as date))::bigint, null, null,
                            c.budget_min, c.budget_max, c.application_deadline::timestamptz
                     from applications a join campaigns c on c.id = a.campaign_id
                     where a.creator_profile_id = :me and a.state = 'INVITED' and c.state = 'OPEN'
                     order by c.application_deadline, a.id limit :limit)
                    order by rank, urgency, id limit :limit
                    """, params, DashboardService::row);
            return new Loaded(counts, rows, terms.newestChanges(dealsOf(rows, "terms_changed")),
                    campaigns.suggestedFor(me, today, SUGGESTED_CAMPAIGNS));
        });
        Set<UUID> brandIds = others(loaded.rows());
        loaded.suggested().forEach(campaign -> brandIds.add(campaign.brandId()));
        if (loaded.counts().invitationBrand() != null) {
            brandIds.add(loaded.counts().invitationBrand());
        }
        Map<UUID, BrandRefView> others = brands.refs(brandIds);
        List<AttentionView> attention = loaded.rows().stream().map(row -> {
            BrandRefView other = others.get(row.otherProfileId());
            return row.view(other == null ? null : other.name(), other == null ? null : other.logo(),
                    row.dealId() == null ? List.of() : loaded.changes().getOrDefault(row.dealId(), List.of()));
        }).toList();
        List<CampaignListingView> suggested = loaded.suggested().stream()
                .map(campaign -> CampaignDashboardReads.listing(campaign, others.get(campaign.brandId()), today)).toList();
        Counts counts = loaded.counts();
        BrandRefView inviter = counts.invitationBrand() == null ? null : others.get(counts.invitationBrand());
        return new CreatorDashboardView(profile,
                profile.accounts().stream().filter(account -> account.connected() && account.stale()).toList(),
                new CreatorStats(counts.waiting(), counts.shortlisted(), counts.invitations(),
                        inviter == null ? null : inviter.name(), counts.activeDeals(), counts.dueThisWeek(), counts.owed(),
                        counts.markedPaid()),
                attention, suggested);
    }

    private static Row row(ResultSet row, int n) throws SQLException {
        return new Row(row.getString("kind"), row.getObject("id", UUID.class), row.getObject("other", UUID.class),
                row.getObject("campaign_id", UUID.class), row.getString("campaign_title"),
                row.getObject("deal_id", UUID.class), row.getObject("payment_id", UUID.class),
                row.getObject("deliverable_id", UUID.class), row.getObject("application_id", UUID.class),
                row.getString("deliverable_title"), row.getObject("amount", Long.class),
                row.getObject("due_date", LocalDate.class), row.getObject("days", Long.class),
                row.getObject("count", Long.class), row.getObject("revisions_left", Integer.class),
                row.getObject("budget_min", Long.class), row.getObject("budget_max", Long.class));
    }

    private static Set<UUID> others(List<Row> rows) {
        return rows.stream().map(Row::otherProfileId).filter(Objects::nonNull).collect(Collectors.toSet());
    }

    private static List<UUID> dealsOf(List<Row> rows, String kind) {
        return rows.stream().filter(row -> row.kind().equals(kind)).map(Row::dealId).toList();
    }
}
