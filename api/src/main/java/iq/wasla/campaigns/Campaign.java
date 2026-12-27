package iq.wasla.campaigns;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import iq.wasla.common.persistence.BaseEntity;
import iq.wasla.profiles.DeliverableFormat;
import iq.wasla.profiles.Platform;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "campaigns")
public class Campaign extends BaseEntity {

    @Column(name = "brand_profile_id", nullable = false, updatable = false)
    private UUID brandProfileId;

    @Column(nullable = false)
    private String title;

    private String summary;

    private String brief;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private String[] requirements = new String[0];

    @Column(name = "budget_min")
    private Long budgetMin;

    @Column(name = "budget_max")
    private Long budgetMax;

    @Column(name = "target_country", nullable = false)
    private String targetCountry = "IQ";

    @Column(name = "follower_min", nullable = false)
    private long followerMin;

    @Column(name = "application_deadline")
    private LocalDate applicationDeadline;

    @Column(name = "content_due_date")
    private LocalDate contentDueDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CampaignState state = CampaignState.DRAFT;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "closing_note")
    private String closingNote;

    @ElementCollection
    @BatchSize(size = 50)
    @CollectionTable(name = "campaign_platforms", joinColumns = @JoinColumn(name = "campaign_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "platform", nullable = false)
    private Set<Platform> platforms = EnumSet.noneOf(Platform.class);

    @ElementCollection
    @BatchSize(size = 50)
    @CollectionTable(name = "campaign_deliverable_types", joinColumns = @JoinColumn(name = "campaign_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "deliverable_type", nullable = false)
    private Set<DeliverableFormat> deliverableTypes = EnumSet.noneOf(DeliverableFormat.class);

    @ElementCollection
    @BatchSize(size = 50)
    @CollectionTable(name = "campaign_niches", joinColumns = @JoinColumn(name = "campaign_id"))
    @OrderColumn(name = "position")
    @Column(name = "niche_id", nullable = false)
    private List<String> nicheIds = new ArrayList<>();

    protected Campaign() {
    }

    public Campaign(UUID brandProfileId, String title) {
        this.brandProfileId = brandProfileId;
        this.title = title;
    }

    public void editText(String title, String summary, String brief, List<String> requirements) {
        this.title = title;
        this.summary = summary;
        this.brief = brief;
        this.requirements = requirements.toArray(String[]::new);
    }

    public void editDates(LocalDate applicationDeadline, LocalDate contentDueDate) {
        this.applicationDeadline = applicationDeadline;
        this.contentDueDate = contentDueDate;
    }

    /** Everything that is locked once the campaign is open. */
    public void editTerms(Set<Platform> platforms, Set<DeliverableFormat> deliverableTypes, Long budgetMin,
            Long budgetMax, List<String> nicheIds, String targetCountry, long followerMin) {
        this.platforms.retainAll(platforms);
        this.platforms.addAll(platforms);
        this.deliverableTypes.retainAll(deliverableTypes);
        this.deliverableTypes.addAll(deliverableTypes);
        this.budgetMin = budgetMin;
        this.budgetMax = budgetMax;
        if (!this.nicheIds.equals(nicheIds)) {
            this.nicheIds.clear();
            this.nicheIds.addAll(nicheIds);
        }
        this.targetCountry = targetCountry;
        this.followerMin = followerMin;
    }

    void enter(CampaignState next, Instant now) {
        state = next;
        if (next == CampaignState.OPEN) {
            publishedAt = now;
        } else if (next == CampaignState.CLOSED) {
            closedAt = now;
        }
    }

    /** FR-09: what the admin who closes the campaign tells its brand. The database takes it only with that close. */
    void closedByAdmin(String note) {
        closingNote = note;
    }

    public String getClosingNote() {
        return closingNote;
    }

    public UUID getBrandProfileId() {
        return brandProfileId;
    }

    public String getTitle() {
        return title;
    }

    public String getSummary() {
        return summary;
    }

    public String getBrief() {
        return brief;
    }

    public List<String> getRequirements() {
        return List.of(requirements);
    }

    public Long getBudgetMin() {
        return budgetMin;
    }

    public Long getBudgetMax() {
        return budgetMax;
    }

    public String getTargetCountry() {
        return targetCountry;
    }

    public long getFollowerMin() {
        return followerMin;
    }

    public LocalDate getApplicationDeadline() {
        return applicationDeadline;
    }

    public LocalDate getContentDueDate() {
        return contentDueDate;
    }

    public CampaignState getState() {
        return state;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public Set<Platform> getPlatforms() {
        return platforms.isEmpty() ? Set.of() : EnumSet.copyOf(platforms);
    }

    public Set<DeliverableFormat> getDeliverableTypes() {
        return deliverableTypes.isEmpty() ? Set.of() : EnumSet.copyOf(deliverableTypes);
    }

    public List<String> getNicheIds() {
        return List.copyOf(nicheIds);
    }
}
