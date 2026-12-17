package iq.wasla.accounts;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

// Transactional so a call from outside a transaction still runs with the caller's RLS context.
@Transactional(readOnly = true)
public interface AccountDocumentRepository extends JpaRepository<AccountDocument, UUID> {

    Optional<AccountDocument> findFirstByUserIdOrderByCreatedAtDescIdDesc(UUID userId);

    List<AccountDocument> findByUserIdInOrderByCreatedAtDescIdDesc(Collection<UUID> userIds);

    List<AccountDocument> findByUserIdOrderByCreatedAtDescIdDesc(UUID userId);
}
