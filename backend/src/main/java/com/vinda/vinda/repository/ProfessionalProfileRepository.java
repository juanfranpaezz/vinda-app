package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.Company;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProfessionalProfileRepository extends JpaRepository<ProfessionalProfile, Long> {

    Optional<ProfessionalProfile> findByUserAccount(UserAccount userAccount);

    Optional<ProfessionalProfile> findByUserAccountId(Long userAccountId);

    @Query("SELECT DISTINCT pp FROM ProfessionalProfile pp " +
           "JOIN pp.userAccount u " +
           "JOIN ProfessionalCompanyAssignment pca ON pca.professional.id = u.id " +
           "WHERE pca.company = :company")
    List<ProfessionalProfile> findByCompany(@Param("company") Company company);

    @Query("SELECT pp FROM ProfessionalProfile pp WHERE pp.userAccount.isActive = true")
    List<ProfessionalProfile> findAllWithActiveAccount(Pageable pageable);

    @Query("SELECT pca.company.id, COUNT(DISTINCT pp.id) " +
           "FROM ProfessionalProfile pp " +
           "JOIN ProfessionalCompanyAssignment pca ON pca.professional.id = pp.userAccount.id " +
           "WHERE pca.company.id IN :companyIds " +
           "GROUP BY pca.company.id")
    List<Object[]> countByCompanyIdIn(@Param("companyIds") List<Long> companyIds);

    @Query("SELECT DISTINCT pp, pca.company.id " +
           "FROM ProfessionalProfile pp " +
           "JOIN ProfessionalCompanyAssignment pca ON pca.professional.id = pp.userAccount.id " +
           "WHERE pca.company.id IN :companyIds")
    List<Object[]> findByCompanyIdIn(@Param("companyIds") java.util.Collection<Long> companyIds);

    /**
     * LF-6 (2026-04-28): Returns professionals with marketplace split active and
     * MP access token expiring before the given horizon.
     * Used by ProfessionalOAuthTokenRefreshScheduler (30-day proactive refresh window).
     * Riesgo R2 investigation 2026-04-28: tokens expire every 6 months.
     */
    @Query("SELECT pp FROM ProfessionalProfile pp " +
           "WHERE pp.marketplaceSplitActive = true " +
           "AND pp.mpTokenExpiresAt IS NOT NULL " +
           "AND pp.mpTokenExpiresAt <= :horizon")
    List<ProfessionalProfile> findExpiringTokenProfessionals(@Param("horizon") LocalDateTime horizon);

    /**
     * FIX F-01 (Agent C2 2026-05-22): devuelve los IDs de profesionales ACTIVOS de la empresa
     * que estén dentro de la lista de IDs proveida. Usado por FormRoutingEngine para filtrar
     * RoutingRule.resolvedProfessionalId apuntando a un profesional desactivado — sin esto
     * el cliente termina con dropdown vacío y sin warning.
     *
     * Multi-tenant safety: filtra por Company via ProfessionalCompanyAssignment + por
     * userAccount.isActive para descartar profesionales soft-deleted.
     */
    @Query("SELECT DISTINCT pp.id FROM ProfessionalProfile pp " +
           "JOIN pp.userAccount u " +
           "JOIN ProfessionalCompanyAssignment pca ON pca.professional.id = u.id " +
           "WHERE pca.company = :company " +
           "AND u.isActive = true " +
           "AND pp.id IN :ids")
    List<Long> findActiveIdsByIdInAndCompany(
            @Param("ids") java.util.Collection<Long> ids,
            @Param("company") Company company);
}
