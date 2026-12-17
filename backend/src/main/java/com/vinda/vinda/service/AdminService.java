package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.admin.*;
import com.vinda.vinda.model.entity.UserAccount;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Service interface for admin panel operations.
 *
 * All methods assume the caller is an authenticated ADMINISTRATOR.
 * No companyId filtering applies here — admins have global access.
 */
public interface AdminService {

    // ===== STATS =====
    AdminStatsDTO getStats();

    AdminMetricsDTO getMetrics();

    // ===== COMPANIES =====
    Page<AdminCompanyListItemDTO> getCompanies(String search, String plan, String status, Pageable pageable);

    AdminCompanyDetailDTO getCompanyDetail(Long companyId);

    AdminCompanyDetailDTO changePlan(Long companyId, AdminChangePlanRequestDTO request,
                                     UserAccount admin, String ipAddress);

    AdminCompanyDetailDTO suspendCompany(Long companyId, AdminSuspendCompanyRequestDTO request,
                                         UserAccount admin, String ipAddress);

    AdminCompanyDetailDTO reactivateCompany(Long companyId, UserAccount admin, String ipAddress);

    // ===== USERS =====
    Page<AdminUserListItemDTO> getUsers(String search, String role, String status, Pageable pageable);

    AdminUserDetailDTO getUserDetail(Long userId);

    AdminUserDetailDTO verifyEmail(Long userId, UserAccount admin, String ipAddress);

    AdminUserDetailDTO toggleActive(Long userId, UserAccount admin, String ipAddress);

    void sendPasswordReset(Long userId, UserAccount admin, String ipAddress);

    // ===== APPOINTMENTS =====
    Page<AdminAppointmentListItemDTO> getAppointments(Long companyId, Long userId, String status,
                                                       String dateFrom, String dateTo,
                                                       boolean includeSoftDeleted, Pageable pageable);

    // ===== HEALTH =====
    AdminHealthDTO getHealth();

    // ===== SEARCH =====
    AdminSearchResultDTO search(String q);

    // ===== AUDIT LOG =====
    Page<AdminAuditLogDTO> getAuditLog(Pageable pageable);
}
