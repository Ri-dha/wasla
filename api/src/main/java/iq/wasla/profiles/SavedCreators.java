package iq.wasla.profiles;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The saved_creators table (V015). Call every method inside a transaction, as the signed-in user. */
@Repository
class SavedCreators {

    private final NamedParameterJdbcTemplate jdbc;

    SavedCreators(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    void add(UUID brandProfileId, UUID creatorProfileId) {
        jdbc.update("insert into saved_creators (brand_profile_id, creator_profile_id) values (:brand, :creator)"
                + " on conflict do nothing", Map.of("brand", brandProfileId, "creator", creatorProfileId));
    }

    void remove(UUID brandProfileId, UUID creatorProfileId) {
        jdbc.update("delete from saved_creators where brand_profile_id = :brand and creator_profile_id = :creator",
                Map.of("brand", brandProfileId, "creator", creatorProfileId));
    }

    /** Newest saved first. */
    List<UUID> of(UUID brandProfileId) {
        return jdbc.queryForList("select creator_profile_id from saved_creators where brand_profile_id = :brand"
                + " order by created_at desc, creator_profile_id", Map.of("brand", brandProfileId), UUID.class);
    }

    /** Which of these creators the user's brand saved; none for a user with no brand profile. */
    Set<UUID> savedBy(UUID userId, Collection<UUID> creatorProfileIds) {
        if (creatorProfileIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(jdbc.queryForList("""
                select s.creator_profile_id from saved_creators s
                join brand_profiles b on b.id = s.brand_profile_id
                where b.user_id = :user and s.creator_profile_id in (:creators)
                """, Map.of("user", userId, "creators", creatorProfileIds), UUID.class));
    }
}
