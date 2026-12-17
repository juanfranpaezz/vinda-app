package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.PaymentIntegration;
import com.vinda.vinda.model.enums.PaymentProvider;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repository for PaymentIntegration entities.
 *
 * All queries are scoped to a specific company — multi-tenant safe.
 * There is no global findAll() — every lookup requires a Company parameter.
 */
@Repository
public interface PaymentIntegrationRepository extends JpaRepository<PaymentIntegration, Long> {

    /**
     * Finds the active integration for a company and provider.
     * Returns empty if the company has not connected this provider yet.
     */
    Optional<PaymentIntegration> findByCompanyAndProviderAndIsActiveTrue(
            Company company, PaymentProvider provider);

    /**
     * Finds any integration (active or inactive) for a company and provider.
     * Used when updating/reconnecting an existing integration.
     */
    Optional<PaymentIntegration> findByCompanyAndProvider(
            Company company, PaymentProvider provider);

    /**
     * Returns true if the company has an active integration with the given provider.
     */
    boolean existsByCompanyAndProviderAndIsActiveTrue(Company company, PaymentProvider provider);

    // ── Admin Finance Queries (cross-company, ADMINISTRATOR role only) ──────────

    /**
     * Count of distinct companies that have at least one active payment integration.
     */
    @Query("SELECT COUNT(DISTINCT pi.company.id) FROM PaymentIntegration pi WHERE pi.isActive = true")
    long countCompaniesWithActiveIntegration();

    /**
     * Companies on paid plans (ASISTENTE, SECRETARIA, OFICINA) that do NOT have an active MercadoPago integration.
     * Used to surface MP adoption gaps in the admin finance health dashboard.
     */
    @Query("SELECT c FROM Company c WHERE c.isActive = true " +
           "AND c.subscriptionPlan IN ('ASISTENTE', 'SECRETARIA', 'OFICINA') " +
           "AND c.id NOT IN (SELECT pi.company.id FROM PaymentIntegration pi WHERE pi.isActive = true)")
    List<Company> findCompaniesWithoutMPIntegration();

    /**
     * Check if a specific company has any active integration.
     */
    @Query("SELECT COUNT(pi) > 0 FROM PaymentIntegration pi WHERE pi.company.id = :companyId AND pi.isActive = true")
    boolean hasActiveIntegrationForCompany(@org.springframework.data.repository.query.Param("companyId") Long companyId);

    /**
     * WAVE-B4 fix CAT09-P-014 (audit 2026-04-25): projection — return only the company ids of active integrations.
     * Replaces findAll() in AdminFinanceServiceImpl which loaded full entities + all lazy relations
     * across all tenants on every dashboard request.
     */
    @Query("SELECT DISTINCT pi.company.id FROM PaymentIntegration pi WHERE pi.isActive = true")
    List<Long> findCompanyIdsWithActiveIntegration();
}
