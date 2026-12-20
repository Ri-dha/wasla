package iq.wasla.profiles;

import java.util.List;
import java.util.UUID;

import iq.wasla.files.FileView;

/** The little a list row needs to show a creator. {@code verified} is false until platforms connect (THE-24). */
public record CreatorRefView(UUID id, UUID userId, String displayName, FileView photo, String cityId,
        List<String> nicheIds, boolean verified) {
}
