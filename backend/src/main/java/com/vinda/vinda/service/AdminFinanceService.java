package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.admin.AdminCompanyDetailDTO;
import com.vinda.vinda.model.dto.admin.AdminCompanyRevenueDTO;
import com.vinda.vinda.model.dto.admin.AdminFinanceHealthDTO;
import com.vinda.vinda.model.dto.admin.AdminFinanceStatsDTO;
import com.vinda.vinda.model.enums.StatsPeriod;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Service for VINDA platform financial intelligence (admin-level).
 *
 * All methods aggregate data across ALL companies — no companyId filter.
 * These methods must only be called from ADMINISTRATOR-secured endpoints.
 *
 * Phase A: built on existing appointment payment data.
 * Future phases will add expense and employee payment aggregation once
 * the Owner Finance module exists.
 */
public interface AdminFinanceService {

    /**
     * Platform-wide financial statistics for a given period.
     * Includes GMV, payment method mix, membership/credit indicators, and MP adoption.
     */
    AdminFinanceStatsDTO getFinanceStats(StatsPeriod period);

    /**
     * Paginated per-company revenue breakdown for a given period.
     * Default sort: revenue descending.
     */
    Page<AdminCompanyRevenueDTO> getCompanyRevenues(StatsPeriod period, Pageable pageable);

    /**
     * Financial health signals: declining revenue, zero-revenue companies,
     * low payment adoption, and missing MP integrations.
     */
    AdminFinanceHealthDTO getFinanceHealth();

    /**
     * Financial summary for a single company (admin detail view).
     * Extends the existing AdminCompanyDetailDTO with financial data.
     */
    AdminCompanyDetailDTO.AdminCompanyFinancialSummaryDTO getCompanyFinancialSummary(Long companyId);
}
