package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.LoyaltyCard;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface LoyaltyCardRepository extends JpaRepository<LoyaltyCard, Long> {

    /**
     * Tarjeta activa (no completada) del cliente en una empresa.
     * Se usa para acumular sellos.
     */
    @Query("SELECT lc FROM LoyaltyCard lc WHERE lc.company.id = :companyId " +
           "AND lc.client.id = :clientId AND lc.completed = false")
    Optional<LoyaltyCard> findActiveByCompanyAndClient(
            @Param("companyId") Long companyId,
            @Param("clientId") Long clientId);

    /**
     * Todas las tarjetas de un cliente en una empresa (historial).
     */
    List<LoyaltyCard> findByCompanyIdAndClientIdOrderByCreatedAtDesc(Long companyId, Long clientId);

    /**
     * Todas las tarjetas de un cliente en todas las empresas (vista cliente).
     */
    @Query("SELECT lc FROM LoyaltyCard lc WHERE lc.client.id = :clientId " +
           "ORDER BY lc.createdAt DESC")
    List<LoyaltyCard> findAllByClientId(@Param("clientId") Long clientId);

    /**
     * Todas las tarjetas de una empresa (vista owner).
     */
    @Query("SELECT lc FROM LoyaltyCard lc WHERE lc.company.id = :companyId " +
           "ORDER BY lc.createdAt DESC")
    List<LoyaltyCard> findAllByCompanyId(@Param("companyId") Long companyId);

    /**
     * Buscar por código de canje (para validar redención).
     */
    Optional<LoyaltyCard> findByRedemptionCode(String redemptionCode);

    /**
     * B6 F-07 fix (2026-04-25): pessimistic-locked active card lookup.
     *
     * Returns the only ACTIVE (not completed) card for client+company, holding a row-level
     * lock until tx commits. Combined with @Version on entity, prevents both:
     *  - Two threads granting a stamp on the same card concurrently (lock serializes).
     *  - A second tx stamping after first marked card completed (re-check completed=false post-lock).
     *
     * Use ONLY inside @Transactional methods. Caller must release tx promptly to avoid lock contention.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT lc FROM LoyaltyCard lc WHERE lc.company.id = :companyId " +
           "AND lc.client.id = :clientId AND lc.completed = false")
    Optional<LoyaltyCard> findActiveByCompanyAndClientForUpdate(
            @Param("companyId") Long companyId,
            @Param("clientId") Long clientId);

    /**
     * B6 F-07 fix (2026-04-25): atomic stamp increment.
     *
     * Atomic UPDATE prevents read-modify-write race when two grant paths
     * (e.g. owner mobile UI + auto-trigger on appointment.complete) target the
     * same active card concurrently. DB serializes the row write; both stamps
     * land instead of one being lost.
     *
     * Returns rows updated (0 = card already completed or deleted, 1 = success).
     * Caller MUST refresh entity after this call (cached snapshot is stale).
     */
    @Modifying
    @Query("UPDATE LoyaltyCard lc SET lc.currentStamps = lc.currentStamps + 1 " +
           "WHERE lc.id = :id AND lc.completed = false")
    int incrementStampAtomic(@Param("id") Long id);
}
