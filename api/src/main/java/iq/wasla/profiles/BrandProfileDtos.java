package iq.wasla.profiles;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import iq.wasla.files.FileView;

public final class BrandProfileDtos {

    private BrandProfileDtos() {
    }

    public record BrandProfileRequest(
            @NotBlank @Size(max = 120) String name,
            UUID logoFileId,
            @Size(max = 300) String website,
            String industryId,
            String country,
            String cityId,
            @Size(max = 600) String description) {
    }

    /**
     * Text the brand has not filled in is an empty string, never null; only the logo is nullable.
     * {@code deleted}: the account was deleted and the profile is empty, name included.
     */
    public record BrandProfileView(
            UUID id,
            UUID userId,
            String name,
            String contactName,
            FileView logo,
            String website,
            String industryId,
            String country,
            String cityId,
            String description,
            Instant createdAt,
            boolean deleted) {

        static BrandProfileView of(BrandProfile profile, FileView logo) {
            return new BrandProfileView(profile.getId(), profile.getUserId(), profile.shownName(),
                    orEmpty(profile.getContactName()), logo, orEmpty(profile.getWebsite()),
                    orEmpty(profile.getIndustryId()), profile.getCountry(), orEmpty(profile.getCityId()),
                    orEmpty(profile.getDescription()), profile.getCreatedAt(), profile.isDeleted());
        }

        private static String orEmpty(String value) {
            return value == null ? "" : value;
        }
    }
}
