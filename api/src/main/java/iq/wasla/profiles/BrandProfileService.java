package iq.wasla.profiles;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import iq.wasla.accounts.User;
import iq.wasla.accounts.UserRepository;
import iq.wasla.accounts.UserRole;
import iq.wasla.accounts.UserStatus;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.common.web.ApiException;
import iq.wasla.files.FilePurpose;
import iq.wasla.files.FileService;
import iq.wasla.files.FileView;
import iq.wasla.files.StoredFile;
import iq.wasla.files.StoredFileRepository;
import iq.wasla.profiles.BrandProfileDtos.BrandProfileRequest;
import iq.wasla.profiles.BrandProfileDtos.BrandProfileView;
import iq.wasla.reference.ReferenceData;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** PRD A4, FR-03: a brand edits its own profile; every signed-in user may read one. */
@Service
public class BrandProfileService {

    private static final String DEFAULT_COUNTRY = "IQ";

    private final BrandProfileRepository profiles;
    private final UserRepository users;
    private final StoredFileRepository storedFiles;
    private final FileService files;
    private final ReferenceData reference;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    BrandProfileService(BrandProfileRepository profiles, UserRepository users, StoredFileRepository storedFiles,
            FileService files, ReferenceData reference, JdbcTemplate jdbc, TransactionTemplate tx) {
        this.profiles = profiles;
        this.users = users;
        this.storedFiles = storedFiles;
        this.files = files;
        this.reference = reference;
        this.jdbc = jdbc;
        this.tx = tx;
    }

    public BrandProfileView mine(UUID userId) {
        return view(ownedBy(userId));
    }

    /** The profile of a brand whose account is suspended or deleted is hidden from everyone but admins. */
    public BrandProfileView byId(UUID id, boolean admin) {
        BrandProfile profile = profiles.findById(id).orElseThrow(BrandProfileService::notFound);
        // users rows are owner-or-admin under row-level security, so the status is read as system.
        UserStatus status = RlsContext.asSystem(tx, () -> users.findById(profile.getUserId()))
                .map(User::getStatus).orElseThrow(BrandProfileService::notFound);
        if (status != UserStatus.ACTIVE && !admin) {
            throw notFound();
        }
        return view(profile);
    }

    /**
     * Brands for list rows, by profile id, suspended ones included: the caller decides which rows to
     * show. Call it outside a transaction, or the logos are read as the user and come back empty.
     */
    public Map<UUID, BrandRefView> refs(Collection<UUID> profileIds) {
        if (profileIds.isEmpty()) {
            return Map.of();
        }
        List<BrandProfile> found = tx.execute(s -> profiles.findAllById(profileIds));
        List<UUID> logoIds = found.stream().map(BrandProfile::getLogoFileId).filter(Objects::nonNull).toList();
        Map<UUID, FileView> logos = logoIds.isEmpty() ? Map.of()
                : RlsContext.asSystem(tx, () -> storedFiles.findAllById(logoIds)).stream()
                        .collect(Collectors.toMap(StoredFile::getId, FileView::of));
        return found.stream().collect(Collectors.toMap(BrandProfile::getId, profile -> new BrandRefView(
                profile.getId(), profile.getUserId(), profile.shownName(),
                profile.getLogoFileId() == null ? null : logos.get(profile.getLogoFileId()),
                orEmpty(profile.getCityId()), orEmpty(profile.getIndustryId()), orEmpty(profile.getWebsite()),
                profile.isDeleted())));
    }

    public BrandProfileView update(UUID userId, BrandProfileRequest request) {
        ownedBy(userId);
        String name = request.name().strip();
        String website = website(request.website());
        String industryId = isBlank(request.industryId()) ? null : reference.requireIndustry(request.industryId());
        String country = isBlank(request.country()) ? DEFAULT_COUNTRY : reference.requireCountry(request.country());
        String cityId = isBlank(request.cityId()) ? null : reference.requireCity(request.cityId());
        String description = isBlank(request.description()) ? null : request.description().strip();
        UUID logoFileId = request.logoFileId() == null ? null
                : files.requireOwnedFile(request.logoFileId(), userId, FilePurpose.LOGO).getId();

        BrandProfile saved = tx.execute(s -> {
            BrandProfile profile = profiles.findByUserId(userId).orElseThrow(BrandProfileService::notFound);
            profile.update(name, logoFileId, website, industryId, country, cityId, description);
            // The account's display name is the brand name: sign-up sets both from one field.
            jdbc.update("update users set display_name = ?, updated_at = now() where id = ? and role = ?"
                    + " and display_name <> ?", name, userId, UserRole.BRAND.name(), name);
            return profiles.saveAndFlush(profile);
        });
        return view(saved);
    }

    // A derived query runs outside a transaction unless given one, and then row-level security sees no user.
    private BrandProfile ownedBy(UUID userId) {
        return tx.execute(s -> profiles.findByUserId(userId)).orElseThrow(BrandProfileService::notFound);
    }

    private BrandProfileView view(BrandProfile profile) {
        // files rows are owner-or-admin too; a logo is public, so any reader gets its reference.
        FileView logo = profile.getLogoFileId() == null ? null
                : RlsContext.asSystem(tx, () -> storedFiles.findById(profile.getLogoFileId()))
                        .map(FileView::of).orElse(null);
        return BrandProfileView.of(profile, logo);
    }

    private static String website(String raw) {
        if (isBlank(raw)) {
            return null;
        }
        String value = raw.strip();
        try {
            URI uri = new URI(value);
            boolean web = "http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme());
            if (web && Optional.ofNullable(uri.getHost()).filter(host -> !host.isBlank()).isPresent()) {
                return value;
            }
        } catch (URISyntaxException e) {
            // answered below
        }
        throw ApiException.invalidField("website", "Enter a web address that starts with http:// or https://");
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "profile_not_found", "Profile not found");
    }
}
