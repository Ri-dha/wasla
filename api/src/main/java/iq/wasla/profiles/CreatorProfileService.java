package iq.wasla.profiles;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import iq.wasla.common.rls.RlsContext;
import iq.wasla.common.security.CurrentUser;
import iq.wasla.common.web.ApiException;
import iq.wasla.files.FilePurpose;
import iq.wasla.files.FileService;
import iq.wasla.files.FileView;
import iq.wasla.files.StoredFile;
import iq.wasla.files.StoredFileRepository;
import iq.wasla.profiles.CreatorCampaignLinks.Links;
import iq.wasla.profiles.CreatorCardView.StartingRate;
import iq.wasla.profiles.CreatorProfileView.CreatorDetails;
import iq.wasla.profiles.CreatorProfileView.CreatorViewer;
import iq.wasla.reference.ReferenceData;
import iq.wasla.reference.ReferenceView.ReferenceItem;
import iq.wasla.stats.SocialAccountViews.CardAccountView;
import iq.wasla.stats.SocialAccountViews.SocialAccountView;
import iq.wasla.stats.SocialAccounts;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FR-05, FR-03: a creator's profile. Reads run as the signed-in user, so row-level security decides
 * who sees a profile: its owner and admins always, anyone else only while the account is active
 * and approved.
 */
@Service
public class CreatorProfileService {

    static final int MAX_NAME_LENGTH = 120;
    static final int MAX_BIO_LENGTH = 600;
    static final int MAX_NICHES = 3;
    private static final Pattern HANDLE = Pattern.compile("[a-z0-9-]{3,40}");

    private final CreatorProfileRepository profiles;
    private final CreatorRateCardRepository rates;
    private final SavedCreators saved;
    private final CreatorCampaignLinks campaignLinks;
    private final SocialAccounts socialAccounts;
    private final StoredFileRepository storedFiles;
    private final FileService files;
    private final ReferenceData reference;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    CreatorProfileService(CreatorProfileRepository profiles, CreatorRateCardRepository rates, SavedCreators saved,
            CreatorCampaignLinks campaignLinks, SocialAccounts socialAccounts, StoredFileRepository storedFiles, FileService files, ReferenceData reference, JdbcTemplate jdbc,
            TransactionTemplate tx) {
        this.profiles = profiles;
        this.rates = rates;
        this.saved = saved;
        this.campaignLinks = campaignLinks;
        this.socialAccounts = socialAccounts;
        this.storedFiles = storedFiles;
        this.files = files;
        this.reference = reference;
        this.jdbc = jdbc;
        this.tx = tx;
    }

    /** What a view needs, read inside a transaction; the lists are lazy. */
    private record Loaded(CreatorProfile profile, List<String> nicheIds, Set<String> languageIds,
            List<CreatorRateCardView> rateCards, List<SocialAccountView> accounts) {
    }

    public CreatorProfileView mine() {
        UUID userId = CurrentUser.id();
        return view(tx.execute(s -> load(profiles.findByUserId(userId).orElseThrow(CreatorProfileService::notFound), true)),
                null);
    }

    /** The signed-in creator as a list row shows them. Call it outside a transaction (the photo is read as system). */
    public CreatorRefView myRef() {
        UUID userId = CurrentUser.id();
        CreatorProfileView view = view(tx.execute(s -> load(profiles.findByUserId(userId)
                .orElseThrow(CreatorProfileService::notFound), true)), null);
        CreatorDetails mine = view.profile();
        return new CreatorRefView(mine.id(), mine.userId(), mine.displayName(), mine.photo(),
                mine.cityId() == null ? "" : mine.cityId(), mine.nicheIds(), view.verified(), false);
    }

    /**
     * Creators for the rows of a deal, by profile id, suspended ones included: the caller has already
     * checked that the viewer shares a deal with each of them. Call it outside a transaction.
     */
    public Map<UUID, CreatorRefView> refs(Collection<UUID> profileIds) {
        if (profileIds.isEmpty()) {
            return Map.of();
        }
        return RlsContext.asSystem(tx, () -> {
            List<CreatorProfile> found = profiles.findAllById(profileIds);
            List<UUID> photoIds = found.stream().map(CreatorProfile::getPhotoFileId).filter(Objects::nonNull).toList();
            Map<UUID, FileView> photos = photoIds.isEmpty() ? Map.of()
                    : storedFiles.findAllById(photoIds).stream()
                            .filter(file -> FilePurpose.PUBLIC.contains(file.getPurpose()))
                            .collect(Collectors.toMap(StoredFile::getId, FileView::of));
            return found.stream().collect(Collectors.toMap(CreatorProfile::getId, profile -> new CreatorRefView(
                    profile.getId(), profile.getUserId(), profile.shownName(),
                    profile.getPhotoFileId() == null ? null : photos.get(profile.getPhotoFileId()),
                    profile.getCityId() == null ? "" : profile.getCityId(), List.copyOf(profile.getNicheIds()),
                    profile.isVerified() && !profile.isDeleted(), profile.isDeleted())));
        });
    }

    /**
     * Creators for list rows, by profile id. Read as the signed-in user, so a creator whose account
     * is no longer active and approved is missing from the answer. For a brand each card says
     * whether the brand saved the creator and which of its open campaigns the creator is on. Call it
     * outside a transaction (the photos are read as system).
     */
    public Map<UUID, CreatorCardView> cards(Collection<UUID> profileIds) {
        return cards(profileIds, null);
    }

    /** As {@link #cards(Collection)}; with a platform, each card's primary account is the one on that platform. */
    public Map<UUID, CreatorCardView> cards(Collection<UUID> profileIds, Platform primaryPlatform) {
        if (profileIds.isEmpty()) {
            return Map.of();
        }
        record Row(CreatorProfile profile, List<String> nicheIds, Set<String> languageIds, CreatorRateCard lowest,
                boolean saved, Links links, List<CardAccountView> accounts) {
        }
        Optional<UUID> brandUserId = hasRole("BRAND") ? CurrentUser.find() : Optional.empty();
        List<Row> rows = tx.execute(s -> {
            Set<UUID> savedIds = brandUserId.map(id -> saved.savedBy(id, profileIds)).orElse(Set.of());
            Map<UUID, Links> links = brandUserId.map(id -> campaignLinks.ofBrand(id, profileIds)).orElse(Map.of());
            Map<UUID, CreatorRateCard> lowest = rates.findByCreatorProfileIdIn(profileIds).stream()
                    .collect(Collectors.toMap(CreatorRateCard::getCreatorProfileId, Function.identity(),
                            BinaryOperator.minBy(Comparator.comparingLong(CreatorRateCard::getPrice)
                                    .thenComparing(CreatorRateCard::getId))));
            Map<UUID, List<CardAccountView>> accounts = socialAccounts.cardAccounts(profileIds);
            return profiles.findAllById(profileIds).stream()
                    .map(profile -> new Row(profile, List.copyOf(profile.getNicheIds()),
                            Set.copyOf(profile.getLanguageIds()), lowest.get(profile.getId()),
                            savedIds.contains(profile.getId()), links.getOrDefault(profile.getId(), Links.NONE),
                            accounts.getOrDefault(profile.getId(), List.of())))
                    .toList();
        });
        List<UUID> photoIds = rows.stream().map(row -> row.profile().getPhotoFileId()).filter(Objects::nonNull).toList();
        Map<UUID, FileView> photos = photoIds.isEmpty() ? Map.of()
                : RlsContext.asSystem(tx, () -> storedFiles.findAllById(photoIds)).stream()
                        .filter(file -> FilePurpose.PUBLIC.contains(file.getPurpose()))
                        .collect(Collectors.toMap(StoredFile::getId, FileView::of));
        return rows.stream().collect(Collectors.toMap(row -> row.profile().getId(), row -> {
            CreatorProfile profile = row.profile();
            CreatorRateCard rate = row.lowest();
            return new CreatorCardView(profile.getId(), profile.getDisplayName(),
                    profile.isPublicProfileEnabled() ? profile.getPublicHandle() : null,
                    profile.getPhotoFileId() == null ? null : photos.get(profile.getPhotoFileId()),
                    row.nicheIds(), profile.getCityId() == null ? "" : profile.getCityId(), profile.getCountry(),
                    inReferenceOrder(row.languageIds()), profile.isVerified(), row.accounts(),
                    primary(row.accounts(), primaryPlatform),
                    rate == null ? null : new StartingRate(rate.getPlatform(), rate.getFormat(), rate.getPrice()),
                    row.saved(), row.links().invitedCampaignIds(), profile.getCreatedAt());
        }));
    }

    CreatorProfileView get(UUID id) {
        UUID userId = CurrentUser.id();
        if (!hasRole("BRAND")) {
            boolean admin = CurrentUser.isAdmin();
            return view(tx.execute(s -> profiles.findById(id)
                    .map(profile -> load(profile, admin || profile.getUserId().equals(userId)))
                    .orElseThrow(CreatorProfileService::notFound)), null);
        }
        record Seen(Loaded loaded, CreatorViewer viewer) {
        }
        Seen seen = tx.execute(s -> {
            Loaded loaded = profiles.findById(id).map(profile -> load(profile, false))
                    .orElseThrow(CreatorProfileService::notFound);
            Links links = campaignLinks.ofBrand(userId, List.of(id)).getOrDefault(id, Links.NONE);
            return new Seen(loaded, new CreatorViewer(saved.savedBy(userId, List.of(id)).contains(id),
                    links.invitedCampaignIds(), links.unavailableCampaignIds()));
        });
        return view(seen.loaded(), seen.viewer());
    }

    CreatorProfileView update(CreatorProfileRequest request) {
        UUID userId = CurrentUser.id();
        if (request == null) {
            throw ApiException.invalidField("displayName", "Enter a display name");
        }
        String displayName = request.displayName() == null ? "" : request.displayName().strip();
        if (displayName.isEmpty() || displayName.length() > MAX_NAME_LENGTH) {
            throw ApiException.invalidField("displayName", "Enter a display name of up to 120 characters");
        }
        String bio = request.bio() == null || request.bio().isBlank() ? null : request.bio().strip();
        if (bio != null && bio.length() > MAX_BIO_LENGTH) {
            throw ApiException.invalidField("bio", "The bio is longer than 600 characters");
        }
        List<String> nicheIds = request.nicheIds() == null ? List.of() : request.nicheIds();
        if (nicheIds.isEmpty() || nicheIds.size() > MAX_NICHES || new HashSet<>(nicheIds).size() != nicheIds.size()) {
            throw ApiException.invalidField("nicheIds", "Choose 1 to 3 different niches");
        }
        nicheIds.forEach(reference::requireNiche);
        String country = reference.requireCountry(request.country());
        String cityId = request.cityId() == null || request.cityId().isBlank() ? null
                : reference.requireCity(request.cityId());
        Set<String> languageIds = new LinkedHashSet<>(request.languageIds() == null ? List.of() : request.languageIds());
        if (languageIds.isEmpty()) {
            throw ApiException.invalidField("languageIds", "Choose at least one language");
        }
        languageIds.forEach(reference::requireLanguage);
        UUID photoFileId = request.photoFileId() == null ? null
                : files.requireOwnedFile(parseId(request.photoFileId()).orElse(null), userId, FilePurpose.AVATAR).getId();

        return view(tx.execute(s -> {
            CreatorProfile profile = profiles.findByUserId(userId).orElseThrow(CreatorProfileService::notFound);
            profile.edit(displayName, photoFileId, bio, List.copyOf(nicheIds), country, cityId, languageIds);
            profiles.flush();
            // The account carries the same name: the header, emails and the admin's list read it from there.
            jdbc.update("update users set display_name = ?, updated_at = now() where id = ?", displayName, userId);
            return load(profile, true);
        }), null);
    }

    CreatorProfileView setPublicLink(CreatorPublicLinkRequest request) {
        UUID userId = CurrentUser.id();
        if (request == null || request.enabled() == null) {
            throw ApiException.invalidField("enabled", "Say whether the public link is on or off");
        }
        return view(tx.execute(s -> {
            CreatorProfile profile = profiles.findByUserId(userId).orElseThrow(CreatorProfileService::notFound);
            profile.setPublicProfileEnabled(request.enabled());
            return load(profile, true);
        }), null);
    }

    /**
     * PRD A6: the public page, for anyone. Read as system, after checking that the link is on and
     * the account is active and approved; every other case answers like an unknown handle.
     */
    CreatorProfileView publicByHandle(String handle) {
        if (handle == null || !HANDLE.matcher(handle).matches()) {
            throw notFound();
        }
        return view(RlsContext.asSystem(tx, () -> profiles.findByPublicHandle(handle)
                .filter(CreatorProfile::isPublicProfileEnabled)
                .filter(profile -> Boolean.TRUE.equals(jdbc.queryForObject(
                        "select app.is_visible_account(?)", Boolean.class, profile.getUserId())))
                .map(profile -> load(profile, false))
                .orElseThrow(CreatorProfileService::notFound)), null);
    }

    /** {@code everyAccount}: for the creator and admins; anyone else sees only the connected accounts. */
    private Loaded load(CreatorProfile profile, boolean everyAccount) {
        return new Loaded(profile, profile.getNicheIds(), profile.getLanguageIds(),
                rates.findByCreatorProfileIdOrderByCreatedAtAscIdAsc(profile.getId()).stream()
                        .map(CreatorRateCardView::of).toList(),
                socialAccounts.ofCreator(profile.getId(), !everyAccount));
    }

    private static CardAccountView primary(List<CardAccountView> accounts, Platform platform) {
        return accounts.stream().filter(account -> platform == null || account.platform() == platform).findFirst().orElse(null);
    }

    private CreatorProfileView view(Loaded loaded, CreatorViewer viewer) {
        CreatorProfile profile = loaded.profile();
        // A photo is a public file, but its row is readable only by its owner and admins.
        FileView photo = profile.getPhotoFileId() == null ? null
                : RlsContext.asSystem(tx, () -> storedFiles.findByIdAndPurposeIn(profile.getPhotoFileId(), FilePurpose.PUBLIC))
                        .map(FileView::of).orElse(null);
        List<String> languageIds = inReferenceOrder(loaded.languageIds());
        List<Platform> rated = loaded.rateCards().stream().map(CreatorRateCardView::platform).toList();

        return new CreatorProfileView(
                new CreatorDetails(profile.getId(), profile.getUserId(), profile.getDisplayName(), profile.getPersonName(), photo,
                        profile.getBio() == null ? "" : profile.getBio(), loaded.nicheIds(), profile.getCountry(),
                        profile.getCityId(), languageIds, profile.getPublicHandle(), profile.isPublicProfileEnabled(),
                        profile.getCreatedAt()),
                loaded.accounts(),
                loaded.rateCards(),
                profile.isVerified(),
                CreatorCompleteness.of(photo != null, profile.getBio(), loaded.nicheIds().size(), languageIds.size(),
                        (int) loaded.accounts().stream().filter(SocialAccountView::connected).count(), rated),
                viewer);
    }

    private List<String> inReferenceOrder(Set<String> languageIds) {
        List<String> order = reference.lists().languages().stream().map(ReferenceItem::id).toList();
        return languageIds.stream().sorted(Comparator.comparingInt(order::indexOf)).toList();
    }

    public static Optional<UUID> parseId(String id) {
        try {
            return Optional.of(UUID.fromString(id));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "profile_not_found", "Profile not found");
    }

    private static boolean hasRole(String role) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> ("ROLE_" + role).equals(a.getAuthority()));
    }
}
