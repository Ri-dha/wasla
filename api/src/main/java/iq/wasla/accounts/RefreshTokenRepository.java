package iq.wasla.accounts;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * Reads the token with {@code select ... for update}. A second transaction asking for the
     * same row waits here until the first commits, then sees what the first one wrote.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RefreshToken t where t.tokenHash = :tokenHash")
    Optional<RefreshToken> findByTokenHashForUpdate(String tokenHash);

    @Modifying
    @Query("update RefreshToken t set t.revokedAt = :now where t.userId = :userId and t.revokedAt is null")
    int revokeAllForUser(UUID userId, Instant now);

    /**
     * Ends every session without leaving revoked tokens behind: presenting one of them later is an
     * unknown token, not a replay that would revoke the sessions started since.
     */
    @Modifying
    @Query("delete from RefreshToken t where t.userId = :userId")
    int deleteAllForUser(UUID userId);
}
