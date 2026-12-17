package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ActionToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface ActionTokenRepository extends JpaRepository<ActionToken, Long> {

    /**
     * Find an unused (usedAt is null) token by ID, with PESSIMISTIC_WRITE lock.
     *
     * Why pessimistic lock: prevents concurrent verify() calls consuming the same token.
     * Two simultaneous requests with the same tokenId would both read usedAt=null without
     * the lock, creating a double-use window. PESSIMISTIC_WRITE serialises them — the second
     * call will see usedAt!=null set by the first. R-STEP-UP race-condition note in ActionToken.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM ActionToken t WHERE t.id = :id AND t.usedAt IS NULL")
    Optional<ActionToken> findUnusedByIdForUpdate(@Param("id") Long id);

    /**
     * Count recent token requests by this admin in the last window.
     * Used for per-admin rate limiting on the request endpoint (max 5 per 15 min per admin).
     */
    long countByAdminIdAndCreatedAtAfter(Long adminId, LocalDateTime since);

    /**
     * Bulk-delete expired tokens. Called by scheduled cleanup to prevent table bloat.
     * Expired tokens are safe to delete; they can never be verified.
     */
    @Modifying
    @Query("DELETE FROM ActionToken t WHERE t.expiresAt < :now")
    int deleteExpiredTokens(@Param("now") LocalDateTime now);
}
