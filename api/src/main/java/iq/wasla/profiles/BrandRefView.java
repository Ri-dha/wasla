package iq.wasla.profiles;

import java.util.UUID;

import iq.wasla.files.FileView;

/** The little a list row needs to show a brand. Text the brand has not filled in is an empty string. */
public record BrandRefView(UUID id, UUID userId, String name, FileView logo, String cityId, String industryId,
        String website) {
}
