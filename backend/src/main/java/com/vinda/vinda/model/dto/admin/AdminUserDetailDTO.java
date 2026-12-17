package com.vinda.vinda.model.dto.admin;

import com.vinda.vinda.model.enums.AccountRole;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminUserDetailDTO {

    private Long id;
    private String email;
    private String fullName;
    /** Refactor 2026-04-27: rol global (USER/ADMIN). Roles intra-empresa van en roleAssignments[]. */
    private AccountRole role;
    private Boolean emailVerified;
    private LocalDateTime emailVerifiedAt;
    private Boolean isActive;
    private LocalDateTime createdAt;
    private LocalDateTime lastLoginAt;

    /** Companies and roles this user belongs to. */
    private List<RoleAssignmentSummaryDTO> roleAssignments;

    /** Last 10 appointments as client. */
    private List<AppointmentSummaryDTO> recentAppointments;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RoleAssignmentSummaryDTO {
        private Long companyId;
        private String companyName;
        private String role;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AppointmentSummaryDTO {
        private Long id;
        private String companyName;
        private String serviceName;
        private String date;
        private String startTime;
        private String status;
    }
}
