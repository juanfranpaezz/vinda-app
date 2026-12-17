package com.vinda.vinda.model.dto.owner;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Detailed CRM view of a single client for the owner dashboard.
 * Used in GET /api/owner/companies/{companyId}/clients/{clientId}/detail
 *
 * Privacy rule: if visitedOnly=true, email and phone are null (visited-only client
 * has no VINDA account and cannot be contacted through the platform).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OwnerClientDetailDTO {

    private Long clientId;

    /** Display name. Always present. */
    private String fullName;

    /**
     * Null when visitedOnly=true — privacy protection.
     * The business cannot contact visited-only clients through VINDA.
     */
    private String email;

    /** Null when visitedOnly=true. */
    private String phone;

    /**
     * True when the client has appointments but no VINDA account (walk-in style).
     * In this case email/phone are hidden per privacy policy.
     */
    private boolean visitedOnly;

    /** Date the client first appeared (first appointment created_at date). */
    private LocalDate registeredAt;

    // ── Appointment stats ────────────────────────────────────────────────────

    private long totalAppointments;
    private long completedAppointments;
    private long cancelledAppointments;
    private long noShowCount;
    private LocalDate lastVisitDate;

    // ── Strike / block info ──────────────────────────────────────────────────

    private int strikeCount;
    // Jackson + Lombok: boolean isXxx → serialized as "xxx" without @JsonProperty.
    // Frontend reads detail.isBlocked in OwnerClientDetailPage.jsx:144 for "Bloqueado" badge — fix restores badge.
    @JsonProperty("isBlocked")
    private boolean isBlocked;

    // ── History ─────────────────────────────────────────────────────────────

    /** Last 50 appointments ordered by date DESC. */
    private List<AppointmentHistoryItemDTO> appointments;

    /** Active memberships in this company (may be empty). */
    private List<ActiveMembershipDTO> activeMemberships;

    /** Active credit packages in this company (may be empty). */
    private List<CreditPackageSummaryDTO> creditPackages;

    // ── Nested DTOs ──────────────────────────────────────────────────────────

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AppointmentHistoryItemDTO {
        private Long appointmentId;
        private LocalDate date;
        private String startTime;
        private String endTime;
        private String serviceName;
        private String professionalName;
        private String status;
        private String branchName;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ActiveMembershipDTO {
        private Long membershipId;
        private String planName;
        private String status;
        private LocalDate startDate;
        private LocalDate endDate;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreditPackageSummaryDTO {
        private Long packageId;
        private String packageName;
        private int totalCredits;
        private int usedCredits;
        private int remainingCredits;
        private LocalDate expirationDate;
        // Jackson + Lombok: boolean isXxx → serialized as "xxx" without @JsonProperty.
        // Field not consumed by OwnerClientDetailPage.jsx currently, but fixing for contract correctness.
        @JsonProperty("isActive")
        private boolean isActive;
    }
}
