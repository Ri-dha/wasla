package iq.wasla.deals;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

// Transactional so a call from outside a transaction still runs with the caller's RLS context.
@Transactional(readOnly = true)
public interface ContractTermsRepository extends JpaRepository<ContractTerms, UUID> {

    List<ContractTerms> findByDealIdOrderByVersionDesc(UUID dealId);

    Optional<ContractTerms> findByDealIdAndVersion(UUID dealId, int version);

    @Query("select t from ContractTerms t, Deal d where d.id = t.dealId and t.version = d.currentVersion and d.id in :dealIds")
    List<ContractTerms> findCurrentOf(Collection<UUID> dealIds);

    @Query("select t from ContractTerms t, Deal d where d.id = t.dealId and t.version = d.currentVersion - 1 and d.id in :dealIds")
    List<ContractTerms> findBeforeCurrentOf(Collection<UUID> dealIds);
}
