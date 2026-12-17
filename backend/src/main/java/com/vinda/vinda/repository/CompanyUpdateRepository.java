package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.CompanyUpdate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CompanyUpdateRepository extends JpaRepository<CompanyUpdate, Long> {

    /** Novedades publicadas de una empresa, ordenadas por fecha de publicación desc. */
    List<CompanyUpdate> findByCompanyIdAndIsPublishedTrueOrderByPublishedAtDesc(Long companyId);

    /** Todas las novedades (borrador + publicadas) de una empresa para el owner. */
    List<CompanyUpdate> findByCompanyIdOrderByCreatedAtDesc(Long companyId);

    /**
     * WAVE-B4 fix CAT09-P-012 (audit 2026-04-25): batch fetch published updates across many companies.
     * Replaces N per-company findByCompanyIdAndIsPublishedTrueOrderByPublishedAtDesc calls in ClientFeed.
     * Pageable lets caller cap result size (default cap 50 in service layer).
     */
    org.springframework.data.domain.Page<CompanyUpdate>
        findByCompanyIdInAndIsPublishedTrueOrderByPublishedAtDesc(
            java.util.Collection<Long> companyIds,
            org.springframework.data.domain.Pageable pageable);
}
