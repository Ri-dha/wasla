package iq.wasla.profiles;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import iq.wasla.common.persistence.BaseEntity;

@Entity
@Table(name = "brand_profiles")
public class BrandProfile extends BaseEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false)
    private String name;

    @Column(name = "contact_name")
    private String contactName;

    @Column(name = "logo_file_id")
    private UUID logoFileId;

    private String website;

    @Column(name = "industry_id")
    private String industryId;

    @Column(nullable = false)
    private String country = "IQ";

    @Column(name = "city_id")
    private String cityId;

    private String description;

    @Column(nullable = false, insertable = false, updatable = false)
    private boolean deleted;

    protected BrandProfile() {
    }

    public BrandProfile(UUID userId, String name) {
        this.userId = userId;
        this.name = name;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public String getContactName() {
        return contactName;
    }

    public UUID getLogoFileId() {
        return logoFileId;
    }

    public String getWebsite() {
        return website;
    }

    public String getIndustryId() {
        return industryId;
    }

    public String getCountry() {
        return country;
    }

    public String getCityId() {
        return cityId;
    }

    public String getDescription() {
        return description;
    }

    /** The account was deleted and the profile emptied (V032). */
    public boolean isDeleted() {
        return deleted;
    }

    /** What others read as the brand's name: nothing once the account is deleted. */
    public String shownName() {
        return deleted ? "" : name;
    }

    public void update(String name, UUID logoFileId, String website, String industryId, String country,
            String cityId, String description) {
        this.name = name;
        this.logoFileId = logoFileId;
        this.website = website;
        this.industryId = industryId;
        this.country = country;
        this.cityId = cityId;
        this.description = description;
    }
}
