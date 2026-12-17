package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ClientMembership;
import com.vinda.vinda.model.enums.MembershipStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ClientMembershipRepository extends JpaRepository<ClientMembership, Long> {

    /** Todas las membresías de una empresa. */
    @Query("SELECT cm FROM ClientMembership cm WHERE cm.company.id = :companyId ORDER BY cm.createdAt DESC")
    List<ClientMembership> findAllByCompanyId(@Param("companyId") Long companyId);

    /** Membresías de un cliente en una empresa. */
    @Query("SELECT cm FROM ClientMembership cm WHERE cm.company.id = :companyId AND cm.client.id = :clientId ORDER BY cm.createdAt DESC")
    List<ClientMembership> findByCompanyIdAndClientId(
            @Param("companyId") Long companyId,
            @Param("clientId") Long clientId);

    /** Membresías activas de un cliente en una empresa. */
    @Query("SELECT cm FROM ClientMembership cm WHERE cm.company.id = :companyId AND cm.client.id = :clientId AND cm.status = :status")
    List<ClientMembership> findByCompanyIdAndClientIdAndStatus(
            @Param("companyId") Long companyId,
            @Param("clientId") Long clientId,
            @Param("status") MembershipStatus status);

    /** Todas las membresías de un cliente (todas las empresas). */
    @Query("SELECT cm FROM ClientMembership cm WHERE cm.client.id = :clientId ORDER BY cm.createdAt DESC")
    List<ClientMembership> findAllByClientId(@Param("clientId") Long clientId);

    /** Buscar membresía por QR code (para verificar en check-in). */
    Optional<ClientMembership> findByQrCode(String qrCode);

    // ── Admin Finance Queries (cross-company, ADMINISTRATOR role only) ──────────

    /**
     * Count of all active memberships across all companies (platform-wide MRR indicator).
     */
    @Query("SELECT COUNT(cm) FROM ClientMembership cm WHERE cm.status = 'ACTIVE'")
    long countActiveMemberships();
}
