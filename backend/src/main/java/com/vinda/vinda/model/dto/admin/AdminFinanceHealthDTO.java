package com.vinda.vinda.model.dto.admin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * Financial health signals for the VINDA admin panel.
 * Surfaces churn risk, zero-revenue companies, payment adoption gaps, and MP integration gaps.
 *
 * All monetary fields use BigDecimal per financial precision policy.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminFinanceHealthDTO {

    /** Companies where revenue dropped vs the previous comparable period. */
    private List<DecliningRevenueDTO> decliningRevenue;

    /** Active companies with $0 paid appointments in the last 30 days. */
    private List<ZeroRevenueCompanyDTO> zeroRevenueCompanies;

    /** Companies that have appointment activity but <10% of appointments marked as paid. */
    private List<LowPaymentAdoptionDTO> lowPaymentAdoption;

    /** Companies on paid plans (ASISTENTE/SECRETARIA/OFICINA) without an active MercadoPago integration. */
    private List<MissingMPIntegrationDTO> missingMPIntegration;

    // ── Nested DTOs ────────────────────────────────────────────────────────────

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DecliningRevenueDTO {
        private Long companyId;
        private String companyName;
        private BigDecimal currentPeriodRevenue;
        private BigDecimal previousPeriodRevenue;
        private Double declinePercent; // negative number (e.g. -35.0 means 35% drop)
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ZeroRevenueCompanyDTO {
        private Long companyId;
        private String companyName;
        private String subscriptionPlan;
        private long daysSinceLastPaidAppointment; // -1 if this company has never had a paid appointment
        private long totalAppointmentsLast30Days;  // they have activity but $0 income
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LowPaymentAdoptionDTO {
        private Long companyId;
        private String companyName;
        private long appointmentsLast30Days;
        private long paidAppointmentsLast30Days;
        private double paymentRate; // paidAppointments / total (0.0 – 1.0)
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MissingMPIntegrationDTO {
        private Long companyId;
        private String companyName;
        private String subscriptionPlan; // ASISTENTE, SECRETARIA or OFICINA
    }
}
