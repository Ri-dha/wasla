package iq.wasla.profiles;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import iq.wasla.common.persistence.BaseEntity;

@Entity
@Table(name = "creator_profiles")
public class CreatorProfile extends BaseEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Column(name = "person_name")
    private String personName;

    @Column(name = "photo_file_id")
    private UUID photoFileId;

    private String bio;

    @Column(nullable = false)
    private String country = "IQ";

    @Column(name = "city_id")
    private String cityId;

    @Column(name = "public_handle", nullable = false, updatable = false)
    private String publicHandle;

    @Column(name = "public_profile_enabled", nullable = false)
    private boolean publicProfileEnabled = true;

    @Column(nullable = false, insertable = false, updatable = false)
    private boolean deleted;

    @Column(nullable = false, insertable = false, updatable = false)
    private boolean verified;

    @ElementCollection
    @CollectionTable(name = "creator_profile_niches", joinColumns = @JoinColumn(name = "creator_profile_id"))
    @OrderColumn(name = "position")
    @Column(name = "niche_id", nullable = false)
    private List<String> nicheIds = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "creator_profile_languages", joinColumns = @JoinColumn(name = "creator_profile_id"))
    @Column(name = "language_id", nullable = false)
    private Set<String> languageIds = new HashSet<>();

    protected CreatorProfile() {
    }

    public CreatorProfile(UUID userId, String displayName, String publicHandle) {
        this.userId = userId;
        this.displayName = displayName;
        this.publicHandle = publicHandle;
    }

    public void edit(String displayName, UUID photoFileId, String bio, List<String> nicheIds, String country,
            String cityId, Set<String> languageIds) {
        this.displayName = displayName;
        this.photoFileId = photoFileId;
        this.bio = bio;
        this.country = country;
        this.cityId = cityId;
        if (!this.nicheIds.equals(nicheIds)) {
            this.nicheIds.clear();
            this.nicheIds.addAll(nicheIds);
        }
        this.languageIds.retainAll(languageIds);
        this.languageIds.addAll(languageIds);
    }

    public void setPublicProfileEnabled(boolean enabled) {
        publicProfileEnabled = enabled;
    }

    /** The account was deleted and the profile emptied (V032). */
    public boolean isDeleted() {
        return deleted;
    }

    /** FR-07: has a connected account synced in the last 7 days; kept by the stats module (V038). */
    public boolean isVerified() {
        return verified;
    }

    /** What others read as the creator's name: nothing once the account is deleted. */
    public String shownName() {
        return deleted ? "" : displayName;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getPersonName() {
        return personName;
    }

    public UUID getPhotoFileId() {
        return photoFileId;
    }

    public String getBio() {
        return bio;
    }

    public String getCountry() {
        return country;
    }

    public String getCityId() {
        return cityId;
    }

    public String getPublicHandle() {
        return publicHandle;
    }

    public boolean isPublicProfileEnabled() {
        return publicProfileEnabled;
    }

    public List<String> getNicheIds() {
        return List.copyOf(nicheIds);
    }

    public Set<String> getLanguageIds() {
        return Set.copyOf(languageIds);
    }
}
