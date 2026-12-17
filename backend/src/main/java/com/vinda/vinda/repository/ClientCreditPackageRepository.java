package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ClientCreditPackage;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface ClientCreditPackageRepository extends JpaRepository<ClientCreditPackage, Long> {

    List<ClientCreditPackage> findByClientIdAndCompanyIdAndIsActive(Long clientId, Long companyId, Boolean isActive);

    List<ClientCreditPackage> findByClientIdAndIsActive(Long clientId, Boolean isActive);

    List<ClientCreditPackage> findByCompanyIdAndIsActive(Long companyId, Boolean isActive);

    /** Busca paquete activo del mismo tipo para verificar duplicados. */
    Optional<ClientCreditPackage> findByClientIdAndCompanyIdAndCreditPackageIdAndIsActive(
            Long clientId, Long companyId, Long creditPackageId, Boolean isActive);

    /** Paquetes activos y pagados de un cliente en una empresa, que aún no vencieron. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ccp FROM ClientCreditPackage ccp WHERE ccp.client.id = :clientId " +
           "AND ccp.company.id = :companyId AND ccp.isActive = true AND ccp.isPaid = true " +
           "AND ccp.expirationDate >= :today AND (ccp.totalCredits - ccp.usedCredits) > 0")
    List<ClientCreditPackage> findUsablePackages(
            @Param("clientId") Long clientId,
            @Param("companyId") Long companyId,
            @Param("today") LocalDate today);

    /** Paquetes que vencen en exactamente N días (para notificación). */
    @Query("SELECT ccp FROM ClientCreditPackage ccp WHERE ccp.isActive = true AND ccp.isPaid = true " +
           "AND ccp.expirationDate = :targetDate AND (ccp.totalCredits - ccp.usedCredits) > 0")
    List<ClientCreditPackage> findExpiringOn(@Param("targetDate") LocalDate targetDate);

    /** Paquetes activos con pocos créditos restantes. */
    @Query("SELECT ccp FROM ClientCreditPackage ccp WHERE ccp.isActive = true AND ccp.isPaid = true " +
           "AND ccp.expirationDate >= :today AND (ccp.totalCredits - ccp.usedCredits) <= :threshold " +
           "AND (ccp.totalCredits - ccp.usedCredits) > 0")
    List<ClientCreditPackage> findWithLowCredits(
            @Param("today") LocalDate today,
            @Param("threshold") int threshold);

    /** Paquetes activos con auto-renovación que vencen en una fecha específica. */
    @Query("SELECT ccp FROM ClientCreditPackage ccp WHERE ccp.isActive = true AND ccp.isPaid = true " +
           "AND ccp.autoRenew = true AND ccp.expirationDate = :targetDate")
    List<ClientCreditPackage> findAutoRenewExpiringOn(@Param("targetDate") LocalDate targetDate);

    // ── Admin Finance Queries (cross-company, ADMINISTRATOR role only) ──────────

    /**
     * Count of all active, paid, non-expired credit packages platform-wide.
     * Used as a proxy MRR indicator in the admin finance dashboard.
     */
    @Query("SELECT COUNT(ccp) FROM ClientCreditPackage ccp " +
           "WHERE ccp.isActive = true AND ccp.isPaid = true " +
           "AND ccp.expirationDate >= :today")
    long countActiveCreditsPackages(@Param("today") LocalDate today);
}
