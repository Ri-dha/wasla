package iq.wasla.deals;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import iq.wasla.common.persistence.BaseEntity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One version of a deal's terms. Its content never changes; a locked version is the contract. */
@Entity
@Table(name = "contract_terms")
public class ContractTerms extends BaseEntity {

    @Column(name = "deal_id", nullable = false, updatable = false)
    private UUID dealId;

    @Column(nullable = false, updatable = false)
    private int version;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false, columnDefinition = "jsonb")
    private String deliverables;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false, columnDefinition = "jsonb")
    private String payments;

    @Column(nullable = false, updatable = false)
    private long price;

    @Column(nullable = false, updatable = false)
    private int revisions;

    @Enumerated(EnumType.STRING)
    @Column(name = "usage_rights", nullable = false, updatable = false)
    private UsageRights usageRights;

    @Enumerated(EnumType.STRING)
    @Column(name = "edited_by", nullable = false, updatable = false)
    private TermsEditor editedBy;

    @Column(name = "edited_by_user_id", updatable = false)
    private UUID editedByUserId;

    @Column(name = "accepted_by_brand_at")
    private Instant acceptedByBrandAt;

    @Column(name = "accepted_by_creator_at")
    private Instant acceptedByCreatorAt;

    @Column(name = "locked_at")
    private Instant lockedAt;

    protected ContractTerms() {
    }

    private ContractTerms(UUID dealId, int version, TermsContent content, TermsEditor editedBy, UUID editedByUserId) {
        this.dealId = dealId;
        this.version = version;
        this.deliverables = content.deliverablesJson();
        this.payments = content.paymentsJson();
        this.price = content.price();
        this.revisions = content.revisions();
        this.usageRights = content.usageRights();
        this.editedBy = editedBy;
        this.editedByUserId = editedByUserId;
    }

    /** FR-17: version 1, drafted from the campaign and the creator's price, accepted by nobody. */
    static ContractTerms firstDraft(UUID dealId, TermsContent content) {
        return new ContractTerms(dealId, 1, content, TermsEditor.SYSTEM, null);
    }

    /** FR-18: the editor stands behind their own version; the other side has not accepted it. */
    static ContractTerms edit(UUID dealId, int version, TermsContent content, Party editor, UUID editorUserId, Instant now) {
        ContractTerms terms = new ContractTerms(dealId, version, content,
                editor == Party.BRAND ? TermsEditor.BRAND : TermsEditor.CREATOR, editorUserId);
        terms.accept(editor, now);
        return terms;
    }

    /** FR-19: the second acceptance locks the version. */
    void accept(Party party, Instant now) {
        if (party == Party.BRAND && acceptedByBrandAt == null) {
            acceptedByBrandAt = now;
        } else if (party == Party.CREATOR && acceptedByCreatorAt == null) {
            acceptedByCreatorAt = now;
        }
        if (acceptedByBrandAt != null && acceptedByCreatorAt != null && lockedAt == null) {
            lockedAt = now;
        }
    }

    boolean acceptedBy(Party party) {
        return (party == Party.BRAND ? acceptedByBrandAt : acceptedByCreatorAt) != null;
    }

    public boolean isLocked() {
        return lockedAt != null;
    }

    TermsContent content() {
        return TermsContent.of(deliverables, price, revisions, usageRights, payments);
    }

    public UUID getDealId() {
        return dealId;
    }

    public int getVersion() {
        return version;
    }

    public long getPrice() {
        return price;
    }

    public int getRevisions() {
        return revisions;
    }

    public UsageRights getUsageRights() {
        return usageRights;
    }

    public TermsEditor getEditedBy() {
        return editedBy;
    }

    public UUID getEditedByUserId() {
        return editedByUserId;
    }

    public Instant getAcceptedByBrandAt() {
        return acceptedByBrandAt;
    }

    public Instant getAcceptedByCreatorAt() {
        return acceptedByCreatorAt;
    }

    public Instant getLockedAt() {
        return lockedAt;
    }
}
