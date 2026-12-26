package iq.wasla.profiles;

import java.util.UUID;

import iq.wasla.files.FileView;

/**
 * The little a list row needs to show a brand. Text the brand has not filled in is an empty string.
 * {@code deleted}: the account was deleted; {@code name} is then empty, except on a deal, which
 * keeps the name the brand had.
 */
public record BrandRefView(UUID id, UUID userId, String name, FileView logo, String cityId, String industryId,
        String website, boolean deleted) {

    public BrandRefView withName(String keptName) {
        return new BrandRefView(id, userId, keptName, logo, cityId, industryId, website, deleted);
    }
}
