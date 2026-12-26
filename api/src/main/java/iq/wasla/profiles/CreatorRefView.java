package iq.wasla.profiles;

import java.util.List;
import java.util.UUID;

import iq.wasla.files.FileView;

/**
 * The little a list row needs to show a creator. {@code verified} is false until platforms connect
 * (THE-24). {@code deleted}: the account was deleted; {@code displayName} is then empty, except on
 * a deal, which keeps the name the creator had.
 */
public record CreatorRefView(UUID id, UUID userId, String displayName, FileView photo, String cityId,
        List<String> nicheIds, boolean verified, boolean deleted) {

    public CreatorRefView withName(String keptName) {
        return new CreatorRefView(id, userId, keptName, photo, cityId, nicheIds, verified, deleted);
    }
}
