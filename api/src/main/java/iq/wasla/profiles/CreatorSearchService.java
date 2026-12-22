package iq.wasla.profiles;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import iq.wasla.common.security.CurrentUser;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * PRD S1, FR-15, FR-16: creator search for brands and admins. Only creators whose account is active
 * and approved are found, whoever asks; the rule is the one the profile policies use.
 */
@Service
class CreatorSearchService {

    static final int DEFAULT_PAGE_SIZE = 12;
    static final int MAX_PAGE_SIZE = 50;

    /** The text a search matches; V014 indexes this exact expression. */
    static final String SEARCH_TEXT = "(p.display_name || ' ' || coalesce(p.person_name, '') || ' ' || coalesce(p.bio, ''))";

    record Query(String text, String nicheId, String country, String languageId, Long priceMax, boolean savedOnly,
            int page, int pageSize) {
    }

    private record Found(List<UUID> ids, long total, int page, int pageSize) {
    }

    private final CreatorProfileService creators;
    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate tx;

    CreatorSearchService(CreatorProfileService creators, NamedParameterJdbcTemplate jdbc, TransactionTemplate tx) {
        this.creators = creators;
        this.jdbc = jdbc;
        this.tx = tx;
    }

    CreatorSearchView search(Query query, boolean asAdmin) {
        UUID userId = CurrentUser.id();
        Found found = tx.execute(s -> find(query, asAdmin, userId));
        Map<UUID, CreatorCardView> cards = creators.cards(found.ids());
        List<CreatorCardView> items = found.ids().stream().map(cards::get).filter(Objects::nonNull).toList();
        int pageCount = (int) Math.max(1, (found.total() + found.pageSize() - 1) / found.pageSize());
        return new CreatorSearchView(items, found.total(), found.page(), found.pageSize(), pageCount);
    }

    private Found find(Query query, boolean asAdmin, UUID userId) {
        Map<String, Object> params = new HashMap<>();
        // Row-level security already keeps a brand to visible creators; it shows an admin every profile.
        StringBuilder where = new StringBuilder(" from creator_profiles p where "
                + (asAdmin ? "app.is_visible_account(p.user_id)" : "true"));
        if (!blank(query.text())) {
            where.append(" and ").append(SEARCH_TEXT).append(" ilike :text escape '!'");
            params.put("text", "%" + escapeLike(query.text().strip()) + "%");
        }
        if (!blank(query.nicheId())) {
            where.append(" and exists (select 1 from creator_profile_niches n"
                    + " where n.creator_profile_id = p.id and n.niche_id = :niche)");
            params.put("niche", query.nicheId().strip());
        }
        if (!blank(query.country())) {
            where.append(" and p.country = :country");
            params.put("country", query.country().strip());
        }
        if (!blank(query.languageId())) {
            where.append(" and exists (select 1 from creator_profile_languages l"
                    + " where l.creator_profile_id = p.id and l.language_id = :language)");
            params.put("language", query.languageId().strip());
        }
        if (query.priceMax() != null) {
            where.append(" and exists (select 1 from rate_cards r where r.creator_profile_id = p.id and r.price <= :priceMax)");
            params.put("priceMax", query.priceMax());
        }
        if (query.savedOnly()) {
            where.append(" and exists (select 1 from saved_creators s join brand_profiles b on b.id = s.brand_profile_id"
                    + " where s.creator_profile_id = p.id and b.user_id = :user)");
            params.put("user", userId);
        }

        int size = query.pageSize() < 1 ? DEFAULT_PAGE_SIZE : Math.min(query.pageSize(), MAX_PAGE_SIZE);
        long total = Objects.requireNonNull(jdbc.queryForObject("select count(*)" + where, params, Long.class));
        int pageCount = (int) Math.max(1, (total + size - 1) / size);
        int page = Math.min(Math.max(query.page(), 1), pageCount);
        params.put("limit", size);
        params.put("offset", (page - 1) * size);
        List<UUID> ids = jdbc.queryForList("select p.id" + where + " order by p.created_at desc, p.id"
                + " limit :limit offset :offset", params, UUID.class);
        return new Found(ids, total, page, size);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String escapeLike(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
