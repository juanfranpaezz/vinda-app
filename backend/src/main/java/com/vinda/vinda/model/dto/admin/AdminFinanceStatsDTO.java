package com.vinda.vinda.model.dto.admin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Platform-wide financial statistics for the VINDA admin panel.
 * Aggregates data across all companies (no companyId filter — admin-only).
 *
 * All monetary fields use BigDecimal (never double) per financial precision policy.
 *
 * Fields that depend on the Owner Finance module (expenses, employee payments)
 * are NOT included here — they will be added when that module exists.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminFinanceStatsDTO {

    // -- Platform GMV (sum of ALL paid amounts across all companies) --
    private BigDecimal platformGMV;           // sum of Appointment.paidAmount where isPaid=true
    private BigDecimal platformGMVPrevPeriod; // same, for previous comparable period
    private Double deltaGMVPercent;           // ((current - prev) / prev) * 100; null if no prev data

    // -- Company revenue breakdown --
    private long companiesWithRevenue;        // companies with paidAmount > 0 in period
    private long companiesWithZeroRevenue;    // active companies with 0 paid appointments
    private BigDecimal avgRevenuePerCompany;  // platformGMV / companiesWithRevenue

    // -- Payment method mix (platform-wide) --
    // Keys match ManualPaymentMethod enum values: CASH, CARD, TRANSFER, MERCADO_PAGO, OTHER
    private Map<String, BigDecimal> revenueByPaymentMethod;

    // -- Membership/Credit indicators (MRR proxy) --
    private long activeMemberships;           // ClientMembership with status=ACTIVE (platform-wide)
    private long activeCreditPackages;        // ClientCreditPackage with isActive=true, isPaid=true, not expired

    // -- Payment integration adoption --
    private long companiesWithMPIntegration;  // companies that have an active MercadoPago integration
    private long totalCompanies;              // total companies (for computing adoption rate in UI)
}
