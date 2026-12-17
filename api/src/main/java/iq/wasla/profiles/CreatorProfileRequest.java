package iq.wasla.profiles;

import java.util.List;

public record CreatorProfileRequest(
        String displayName,
        String photoFileId,
        String bio,
        List<String> nicheIds,
        String country,
        String cityId,
        List<String> languageIds) {
}
