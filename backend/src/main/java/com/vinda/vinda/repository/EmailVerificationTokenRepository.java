package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.EmailVerificationToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface EmailVerificationTokenRepository extends JpaRepository<EmailVerificationToken, Long> {

    Optional<EmailVerificationToken> findByToken(String token);

    long countByUserAccountIdAndCreatedAtAfter(Long userId, LocalDateTime since);

    // 6-digit code flow (2026-05-16): find the active (un-used, un-expired) token for a user.
    // Used by verifyByCode() — service hashes the incoming code, then we lookup by user+hash.
    // Ordering by id DESC ensures we get the most recent token if multiple exist (defense
    // against race where resend created a second token before the first was deleted).
    @Query("SELECT t FROM EmailVerificationToken t " +
           "WHERE t.userAccount.id = :userId " +
           "AND t.usedAt IS NULL " +
           "ORDER BY t.id DESC")
    java.util.List<EmailVerificationToken> findActiveByUserIdOrderByIdDesc(@Param("userId") Long userId);

    // 6-digit code flow (2026-05-16): invalidate all active tokens for a user.
    // Called on resend to ensure only one active code exists at a time. Setting usedAt=now is
    // softer than DELETE: preserves audit trail of attempts and respects FK relations.
    @Modifying
    @Query("UPDATE EmailVerificationToken t SET t.usedAt = :now " +
           "WHERE t.userAccount.id = :userId AND t.usedAt IS NULL")
    int invalidateActiveByUserId(@Param("userId") Long userId, @Param("now") LocalDateTime now);

    @Modifying
    @Query("DELETE FROM EmailVerificationToken t WHERE t.expiresAt < :now")
    int deleteExpiredTokens(@Param("now") LocalDateTime now);
}
