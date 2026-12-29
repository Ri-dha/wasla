package iq.wasla.dataexport;

import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import iq.wasla.common.ratelimit.RateLimiter;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * NFR-06, FR-03: everything Wasla holds that is the caller's own, read as the caller, so row-level
 * security already keeps other people's rows out; each query names the caller as well. No password
 * hash, token or object key is selected, nor a platform's token or its own id of an account. Files are listed by name, not embedded. Of other people
 * it holds only what the caller already reads on a shared deal and their public name.
 */
@Service
class DataExportService {

    /** Each section is one query that answers with JSON; {@code :me} is the caller's user id. */
    private static final Map<String, String> SECTIONS = sections();

    private final NamedParameterJdbcTemplate jdbc;
    private final RateLimiter rateLimiter;
    private final TransactionTemplate tx;
    private final JsonMapper json;
    private final Clock clock;

    DataExportService(NamedParameterJdbcTemplate jdbc, RateLimiter rateLimiter, TransactionTemplate tx, Clock clock) {
        this.jdbc = jdbc;
        this.rateLimiter = rateLimiter;
        this.tx = tx;
        this.json = JsonMapper.builder().build();
        this.clock = clock;
    }

    byte[] export(UUID userId) {
        rateLimiter.check("export:user:" + userId, 3, Duration.ofHours(1));
        ObjectNode file = json.createObjectNode();
        file.put("exportedAt", clock.instant().toString());
        tx.executeWithoutResult(s -> SECTIONS.forEach((name, sql) -> file.set(name,
                json.readTree(jdbc.queryForObject(sql, Map.of("me", userId), String.class)))));
        return json.writerWithDefaultPrettyPrinter().writeValueAsBytes(file);
    }

    private static Map<String, String> sections() {
        Map<String, String> sql = new LinkedHashMap<>();
        sql.put("account", """
                select jsonb_build_object('id', u.id, 'email', u.email, 'pendingEmail', u.pending_email,
                    'displayName', u.display_name, 'role', u.role, 'status', u.status, 'reviewStatus', u.review_status,
                    'emailVerifiedAt', u.email_verified_at, 'passwordChangedAt', u.password_changed_at,
                    'createdAt', u.created_at)::text
                from users u where u.id = :me
                """);
        sql.put("settings", """
                select jsonb_build_object('language', u.locale,
                    'emailNotices', coalesce((select jsonb_object_agg(p.topic, p.email) from notification_prefs p
                                              where p.user_id = u.id), '{}'::jsonb))::text
                from users u where u.id = :me
                """);
        sql.put("documents", """
                select coalesce(jsonb_agg(jsonb_build_object('kind', d.kind, 'decision', d.decision, 'note', d.note,
                    'file', f.original_name, 'uploadedAt', d.created_at, 'decidedAt', d.decided_at) order by d.created_at), '[]'::jsonb)::text
                from account_documents d join files f on f.id = d.file_id where d.user_id = :me
                """);
        sql.put("brandProfile", """
                select coalesce((select jsonb_build_object('id', b.id, 'name', b.name, 'contactName', b.contact_name,
                    'logo', (select f.original_name from files f where f.id = b.logo_file_id), 'website', b.website,
                    'industryId', b.industry_id, 'country', b.country, 'cityId', b.city_id, 'description', b.description,
                    'createdAt', b.created_at)
                  from brand_profiles b where b.user_id = :me), 'null'::jsonb)::text
                """);
        sql.put("creatorProfile", """
                select coalesce((select jsonb_build_object('id', p.id, 'displayName', p.display_name, 'personName', p.person_name,
                    'photo', (select f.original_name from files f where f.id = p.photo_file_id), 'bio', p.bio,
                    'country', p.country, 'cityId', p.city_id, 'publicHandle', p.public_handle,
                    'publicProfileEnabled', p.public_profile_enabled,
                    'nicheIds', coalesce((select jsonb_agg(n.niche_id order by n.position) from creator_profile_niches n
                                          where n.creator_profile_id = p.id), '[]'::jsonb),
                    'languageIds', coalesce((select jsonb_agg(l.language_id order by l.language_id) from creator_profile_languages l
                                             where l.creator_profile_id = p.id), '[]'::jsonb),
                    'createdAt', p.created_at)
                  from creator_profiles p where p.user_id = :me), 'null'::jsonb)::text
                """);
        sql.put("rateCard", """
                select coalesce(jsonb_agg(jsonb_build_object('platform', lower(r.platform), 'format', lower(r.format),
                    'price', r.price, 'quantity', r.quantity) order by r.created_at, r.id), '[]'::jsonb)::text
                from rate_cards r join creator_profiles p on p.id = r.creator_profile_id where p.user_id = :me
                """);
        sql.put("platformAccounts", """
                select coalesce(jsonb_agg(jsonb_build_object('platform', lower(a.platform), 'handle', a.handle,
                    'status', lower(a.status), 'connectedAt', a.connected_at, 'lastSyncedAt', a.last_synced_at,
                    'snapshots', coalesce((select jsonb_agg(jsonb_build_object('day', s.day, 'followers', s.followers,
                            'avgViews', s.avg_views, 'avgLikes', s.avg_likes, 'avgComments', s.avg_comments,
                            'engagementRate', s.engagement_rate, 'audienceByCountry', s.audience_by_country,
                            'audienceByAge', s.audience_by_age, 'takenAt', s.taken_at) order by s.day)
                        from stats_snapshots s where s.account_id = a.id), '[]'::jsonb)) order by a.platform), '[]'::jsonb)::text
                from social_accounts a join creator_profiles p on p.id = a.creator_profile_id where p.user_id = :me
                """);
        sql.put("postNumbers", """
                select coalesce(jsonb_agg(jsonb_build_object('dealId', x.deal_id, 'title', x.title,
                    'platform', lower(x.platform), 'postUrl', x.post_url, 'views', s.views, 'likes', s.likes,
                    'comments', s.comments, 'postedAt', s.posted_at, 'readAt', s.read_at,
                    'notAvailable', lower(s.unavailable)) order by x.approved_at, x.id), '[]'::jsonb)::text
                from deliverables x join deals d on d.id = x.deal_id
                join creator_profiles p on p.id = d.creator_profile_id
                cross join lateral (select n.* from post_stats n where n.deliverable_id = x.id
                                    order by n.day desc limit 1) s
                where p.user_id = :me
                """);
        sql.put("savedCreators", """
                select coalesce(jsonb_agg(jsonb_build_object('creatorId', s.creator_profile_id,
                    'displayName', (select p.display_name from creator_profiles p where p.id = s.creator_profile_id and not p.deleted),
                    'savedAt', s.created_at) order by s.created_at), '[]'::jsonb)::text
                from saved_creators s join brand_profiles b on b.id = s.brand_profile_id where b.user_id = :me
                """);
        sql.put("campaigns", """
                select coalesce(jsonb_agg(jsonb_build_object('id', c.id, 'title', c.title, 'summary', c.summary, 'brief', c.brief,
                    'requirements', to_jsonb(c.requirements), 'budgetMin', c.budget_min, 'budgetMax', c.budget_max,
                    'targetCountry', c.target_country, 'followerMin', c.follower_min,
                    'applicationDeadline', c.application_deadline, 'contentDueDate', c.content_due_date,
                    'state', lower(c.state), 'createdAt', c.created_at, 'publishedAt', c.published_at, 'closedAt', c.closed_at,
                    'platforms', coalesce((select jsonb_agg(lower(x.platform) order by x.platform) from campaign_platforms x
                                           where x.campaign_id = c.id), '[]'::jsonb),
                    'deliverableTypes', coalesce((select jsonb_agg(lower(x.deliverable_type) order by x.deliverable_type)
                                                  from campaign_deliverable_types x where x.campaign_id = c.id), '[]'::jsonb),
                    'nicheIds', coalesce((select jsonb_agg(x.niche_id order by x.position) from campaign_niches x
                                          where x.campaign_id = c.id), '[]'::jsonb)) order by c.created_at, c.id), '[]'::jsonb)::text
                from campaigns c join brand_profiles b on b.id = c.brand_profile_id where b.user_id = :me
                """);
        sql.put("applications", """
                select coalesce(jsonb_agg(jsonb_build_object('id', a.id, 'campaignId', a.campaign_id,
                    'campaignTitle', (select c.title from campaigns c where c.id = a.campaign_id),
                    'state', lower(a.state), 'origin', lower(a.origin), 'pitch', a.pitch, 'proposedPrice', a.proposed_price,
                    'appliedAt', a.applied_at, 'decidedAt', a.decided_at) order by a.applied_at, a.id), '[]'::jsonb)::text
                from applications a join creator_profiles p on p.id = a.creator_profile_id where p.user_id = :me
                """);
        sql.put("deals", """
                select coalesce(jsonb_agg(jsonb_build_object('id', d.id, 'campaignId', d.campaign_id,
                    'campaignTitle', (select c.title from campaigns c where c.id = d.campaign_id),
                    'mySide', case when b.user_id = :me then 'brand' else 'creator' end,
                    'otherSide', case when b.user_id = :me
                        then coalesce(d.kept_creator_name, case when not p.deleted then p.display_name end)
                        else coalesce(d.kept_brand_name, case when not b.deleted then b.name end) end,
                    'state', lower(d.state), 'revisionsUsed', d.revisions_used, 'createdAt', d.created_at,
                    'startedAt', d.started_at, 'completedAt', d.completed_at, 'cancelledAt', d.cancelled_at,
                    'terms', coalesce((select jsonb_agg(jsonb_build_object('version', t.version, 'price', t.price,
                            'revisions', t.revisions, 'usageRights', lower(t.usage_rights), 'deliverables', t.deliverables,
                            'payments', t.payments, 'editedBy', lower(t.edited_by), 'createdAt', t.created_at,
                            'acceptedByBrandAt', t.accepted_by_brand_at, 'acceptedByCreatorAt', t.accepted_by_creator_at,
                            'lockedAt', t.locked_at) order by t.version)
                        from contract_terms t where t.deal_id = d.id), '[]'::jsonb),
                    'deliverables', coalesce((select jsonb_agg(jsonb_build_object('title', x.title, 'type', lower(x.type),
                            'platform', lower(x.platform), 'dueDate', x.due_date, 'state', lower(x.state), 'postUrl', x.post_url,
                            'screenshot', (select f.original_name from files f where f.id = x.screenshot_file_id),
                            'submittedAt', x.submitted_at, 'approvedAt', x.approved_at, 'changeNote', x.change_note)
                            order by x.position)
                        from deliverables x where x.deal_id = d.id), '[]'::jsonb),
                    'payments', coalesce((select jsonb_agg(jsonb_build_object('sequence', y.sequence, 'amount', y.amount,
                            'currency', y.currency, 'dueDate', y.due_date, 'state', lower(y.state), 'trigger', lower(y.due_trigger),
                            'reference', y.reference,
                            'receipt', (select f.original_name from files f where f.id = y.receipt_file_id),
                            'markedPaidAt', y.marked_paid_at, 'confirmedAt', y.confirmed_at,
                            'notReceivedNote', y.not_received_note) order by y.sequence)
                        from payments y where y.deal_id = d.id), '[]'::jsonb)) order by d.created_at, d.id), '[]'::jsonb)::text
                from deals d join brand_profiles b on b.id = d.brand_profile_id
                left join creator_profiles p on p.id = d.creator_profile_id
                where b.user_id = :me or p.user_id = :me
                """);
        sql.put("messages", """
                select coalesce(jsonb_agg(jsonb_build_object('dealId', m.deal_id, 'body', m.body, 'sentAt', m.created_at,
                    'attachments', coalesce((select jsonb_agg(f.original_name order by a.position)
                                             from message_attachments a join files f on f.id = a.file_id
                                             where a.message_id = m.id), '[]'::jsonb)) order by m.created_at, m.seq), '[]'::jsonb)::text
                from messages m where m.kind = 'USER' and m.author_user_id = :me
                """);
        sql.put("notifications", """
                select coalesce(jsonb_agg(jsonb_build_object('kind', n.kind, 'facts', n.params, 'campaignId', n.campaign_id,
                    'dealId', n.deal_id, 'at', n.event_at, 'readAt', n.read_at) order by n.event_at, n.id), '[]'::jsonb)::text
                from notifications n where n.user_id = :me
                """);
        sql.put("files", """
                select coalesce(jsonb_agg(jsonb_build_object('id', f.id, 'name', f.original_name, 'purpose', lower(f.purpose),
                    'contentType', f.content_type, 'size', f.size_bytes, 'uploadedAt', f.created_at) order by f.created_at, f.id), '[]'::jsonb)::text
                from files f where f.owner_id = :me
                """);
        return sql;
    }
}
