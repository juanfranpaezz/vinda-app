package com.vinda.vinda.model.dto.admin;

import com.vinda.vinda.model.enums.SubscriptionPlan;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminCompanyDetailDTO {

    private Long id;
    private String name;
    private String legalName;
    private String taxId;
    private String category;
    private SubscriptionPlan subscriptionPlan;
    private Boolean isActive;
    private Boolean isTemporarilyClosed;
    private String closureMessage;
    private Boolean visibleInPublicSearch;
    private String phone;
    private String contactEmail;
    private String websiteUrl;
    private LocalDateTime createdAt;

    // Relations summary
    private int branchCount;
    private int serviceCount;
    private int professionalCount;

    // Onboarding checklist
    private boolean hasBranches;
    private boolean hasServices;
    private boolean hasProfessionals;
    private boolean hasGeneratedAppointments;

    // Stats
    private long appointmentsLast30Days;
    private LocalDateTime lastActivityAt;

    // Financial summary (Phase A — populated from appointment payment data)
    private AdminCompanyFinancialSummaryDTO financialSummary;

    // Nested lists (lightweight)
    private List<AdminBranchSummaryDTO> branches;
    private List<AdminServiceSummaryDTO> services;
    private List<AdminProfessionalSummaryDTO> professionals;

    /**
     * Financial summary for a single company — shown in the admin company detail view.
     *
     * Fields marked with "Owner Finance" will be null until that module is built.
     * All monetary fields use BigDecimal per financial precision policy.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AdminCompanyFinancialSummaryDTO {
        private BigDecimal revenueLast30Days;       // sum paidAmount, last 30 days
        private BigDecimal revenuePrev30Days;       // sum paidAmount, 30–60 days ago (for delta)
        private Double deltaRevenuePercent;

        private long paidAppointmentsLast30Days;
        private long totalAppointmentsLast30Days;   // mirrors parent field but scoped to finance context
        private double paymentRate;                 // paidAppointments / totalAppointments (0.0–1.0)

        // Key: ManualPaymentMethod name (CASH, CARD, TRANSFER, MERCADO_PAGO, OTHER)
        private Map<String, BigDecimal> revenueByMethod;

        private boolean hasMPIntegration;
        private LocalDate mpIntegrationDate;        // null if not connected

        // -- Owner Finance module fields (null until expenses/employee modules exist) --
        private BigDecimal totalExpensesLast30Days; // null — requires Owner Finance module
        private BigDecimal netProfitLast30Days;     // null — requires Owner Finance module
        private Long pendingEmployeePayments;       // null — requires EmployeePayment entity
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AdminBranchSummaryDTO {
        private Long id;
        private String name;
        private Boolean isActive;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AdminServiceSummaryDTO {
        private Long id;
        private String name;
        private Integer durationMinutes;
        private Boolean isActive;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AdminProfessionalSummaryDTO {
        private Long id;
        private String fullName;
        private String email;
    }
}
