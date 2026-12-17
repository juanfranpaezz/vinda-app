package com.vinda.vinda.model.dto.admin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Per-company revenue summary for the admin finance dashboard.
 * Used in the paginated /api/admin/finance/companies endpoint.
 *
 * All monetary fields use BigDecimal per financial precision policy.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminCompanyRevenueDTO {

    private Long companyId;
    private String companyName;
    private String subscriptionPlan;    // ESENCIAL / ASISTENTE / SECRETARIA / OFICINA

    private BigDecimal totalRevenue;       // sum paidAmount in period
    private BigDecimal prevPeriodRevenue;  // sum paidAmount in previous comparable period
    private Double deltaRevenuePercent;    // ((current - prev) / prev) * 100; null if no prev data

    private long paidAppointments;         // count where isPaid=true in period
    private long totalAppointments;        // count of non-AVAILABLE appointments in period

    private boolean hasMPIntegration;      // company has an active MercadoPago connection
    private LocalDate lastPaidAppointmentDate; // most recent date with a paid appointment; null if never
}
