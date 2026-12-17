package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CompanyFAQ;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CompanyFAQRepository extends JpaRepository<CompanyFAQ, Long> {

    /** Todas las FAQs de una empresa (activas e inactivas), ordenadas por displayOrder. */
    List<CompanyFAQ> findByCompanyOrderByDisplayOrderAsc(Company company);

    /** Solo las FAQs activas de una empresa (para el muro público), ordenadas. */
    List<CompanyFAQ> findByCompanyAndIsActiveTrueOrderByDisplayOrderAsc(Company company);

    long countByCompany(Company company);

    /**
     * Vector-DB Analysis 2026-04-25 trigger 1 ("&gt;100 FAQs por algún negocio"):
     * count companies whose active-FAQ count exceeds the given threshold.
     * Single GROUP BY query — avoids N+1 across all companies.
     */
    @Query("SELECT COUNT(c) FROM Company c WHERE " +
           "(SELECT COUNT(f) FROM CompanyFAQ f WHERE f.company = c AND f.isActive = true) > :threshold")
    long countCompaniesWithActiveFAQsAbove(long threshold);
}
