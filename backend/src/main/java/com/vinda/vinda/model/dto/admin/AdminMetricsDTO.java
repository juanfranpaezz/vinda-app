package com.vinda.vinda.model.dto.admin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Basic internal metrics for the VINDA admin panel.
 * Simple counts and totals across the entire platform (no companyId filter).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminMetricsDTO {

    private long totalCompanies;
    private long totalUsers;
    private long totalAppointments;
    private BigDecimal totalRevenue;          // sum of paidAmount on all paid appointments
    private long activeSubscriptions;         // companies with active/non-null subscription plan
    private long newSignupsThisMonth;         // users created in current calendar month
}
