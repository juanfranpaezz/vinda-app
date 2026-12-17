package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.admin.*;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AccountRole;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.AdminAuditLogService;
import com.vinda.vinda.service.AdminFinanceService;
import com.vinda.vinda.service.AdminService;
import com.vinda.vinda.service.PasswordResetService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminServiceImpl implements AdminService {

    private final UserAccountRepository userAccountRepository;
    private final CompanyRepository companyRepository;
    private final AppointmentRepository appointmentRepository;
    private final BranchRepository branchRepository;
    private final ServiceRepository serviceRepository;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final UserRoleAssignmentRepository userRoleAssignmentRepository;
    private final AdminAuditLogRepository adminAuditLogRepository;
    private final AdminAuditLogService adminAuditLogService;
    private final PasswordResetService passwordResetService;
    private final AdminFinanceService adminFinanceService;

    // ===== STATS =====

    @Override
    public AdminStatsDTO getStats() {
        LocalDate today = LocalDate.now();
        LocalDate weekStart = today.minusDays(6);
        LocalDate monthStart = today.minusDays(29);
        LocalDateTime weekStartDt = weekStart.atStartOfDay();

        long totalUsers = userAccountRepository.count();
        long totalCompanies = companyRepository.count();
        long activeCompanies = companyRepository.countByIsActiveTrue();
        long todayAppointments = appointmentRepository.countByDateExcludingAvailable(today);
        long weekAppointments = appointmentRepository.countByDateBetweenExcludingAvailable(weekStart, today);
        long monthAppointments = appointmentRepository.countByDateBetweenExcludingAvailable(monthStart, today);
        long newUsersThisWeek = userAccountRepository.countCreatedSince(weekStartDt);
        long newCompaniesThisWeek = companyRepository.countCreatedSince(weekStartDt);

        return AdminStatsDTO.builder()
                .totalUsers(totalUsers)
                .totalCompanies(totalCompanies)
                .activeCompanies(activeCompanies)
                .totalAppointmentsToday(todayAppointments)
                .totalAppointmentsThisWeek(weekAppointments)
                .totalAppointmentsThisMonth(monthAppointments)
                .newUsersThisWeek(newUsersThisWeek)
                .newCompaniesThisWeek(newCompaniesThisWeek)
                .build();
    }

    @Override
    public AdminMetricsDTO getMetrics() {
        LocalDate today = LocalDate.now();
        LocalDate monthStart = today.withDayOfMonth(1);
        LocalDateTime monthStartDt = monthStart.atStartOfDay();

        long totalCompanies = companyRepository.count();
        long totalUsers = userAccountRepository.count();
        long totalAppointments = appointmentRepository.countNonAvailable();
        java.math.BigDecimal totalRevenue = appointmentRepository.sumPaidAmount();
        long activeSubscriptions = companyRepository.countBySubscriptionPlanNotNull();
        long newSignupsThisMonth = userAccountRepository.countCreatedSince(monthStartDt);

        return AdminMetricsDTO.builder()
                .totalCompanies(totalCompanies)
                .totalUsers(totalUsers)
                .totalAppointments(totalAppointments)
                .totalRevenue(totalRevenue != null ? totalRevenue : java.math.BigDecimal.ZERO)
                .activeSubscriptions(activeSubscriptions)
                .newSignupsThisMonth(newSignupsThisMonth)
                .build();
    }

    // ===== COMPANIES =====

    @Override
    public Page<AdminCompanyListItemDTO> getCompanies(String search, String plan, String status, Pageable pageable) {
        SubscriptionPlan planEnum = (plan != null && !plan.isBlank()) ? SubscriptionPlan.valueOf(plan.toUpperCase()) : null;
        Boolean isActive = parseStatusFilter(status);

        Page<Company> companies = companyRepository.findAllForAdmin(planEnum, isActive, nullIfBlank(search), pageable);

        LocalDate thirtyDaysAgo = LocalDate.now().minusDays(30);

        // Batch-fetch professional counts for all companies on this page (avoids N+1 — R-26)
        List<Long> pageCompanyIds = companies.getContent().stream()
                .map(Company::getId)
                .collect(Collectors.toList());
        Map<Long, Long> profCountMap = pageCompanyIds.isEmpty()
                ? Map.of()
                : toCountMap(professionalProfileRepository.countByCompanyIdIn(pageCompanyIds));

        return companies.map(c -> {
            long professionals = profCountMap.getOrDefault(c.getId(), 0L);
            long apptLast30 = appointmentRepository.countByCompanyAndDateAfter(c.getId(), thirtyDaysAgo);
            LocalDate lastActivityDate = appointmentRepository.findLastActivityDateByCompany(c.getId());
            LocalDateTime lastActivity = lastActivityDate != null ? lastActivityDate.atStartOfDay() : null;

            return AdminCompanyListItemDTO.builder()
                    .id(c.getId())
                    .name(c.getName())
                    .subscriptionPlan(c.getSubscriptionPlan())
                    .isActive(c.getIsActive())
                    .isTemporarilyClosed(c.getIsTemporarilyClosed())
                    .createdAt(c.getCreatedAt())
                    .lastActivity(lastActivity)
                    .professionalsCount(professionals)
                    .appointmentsLast30Days(apptLast30)
                    .build();
        });
    }

    @Override
    public AdminCompanyDetailDTO getCompanyDetail(Long companyId) {
        Company c = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", "id", String.valueOf(companyId)));
        return buildCompanyDetail(c);
    }

    @Override
    @Transactional
    public AdminCompanyDetailDTO changePlan(Long companyId, AdminChangePlanRequestDTO request,
                                             UserAccount admin, String ipAddress) {
        Company c = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", "id", String.valueOf(companyId)));
        SubscriptionPlan oldPlan = c.getSubscriptionPlan();
        c.setSubscriptionPlan(request.getPlan());
        companyRepository.save(c);

        adminAuditLogService.log(admin, "CHANGE_PLAN", "COMPANY", companyId,
                String.format("{\"from\":\"%s\",\"to\":\"%s\"}", oldPlan, request.getPlan()), ipAddress);

        return buildCompanyDetail(c);
    }

    @Override
    @Transactional
    public AdminCompanyDetailDTO suspendCompany(Long companyId, AdminSuspendCompanyRequestDTO request,
                                                 UserAccount admin, String ipAddress) {
        Company c = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", "id", String.valueOf(companyId)));
        c.setIsActive(false);
        companyRepository.save(c);

        // Always deactivate future AVAILABLE slots so they stop appearing in public search.
        // This happens regardless of isCancelFutureAppointments (which covers booked slots).
        List<Appointment> availableSlots = appointmentRepository.findFutureAvailableByCompany(companyId, LocalDate.now());
        for (Appointment a : availableSlots) {
            a.setIsActive(false);
        }
        if (!availableSlots.isEmpty()) {
            appointmentRepository.saveAll(availableSlots);
            log.info("[AdminService] Deactivated {} future AVAILABLE slots for suspended company {}", availableSlots.size(), companyId);
        }

        int cancelledCount = 0;
        if (request.isCancelFutureAppointments()) {
            List<Appointment> future = appointmentRepository.findFutureBookedByCompany(companyId, LocalDate.now());
            for (Appointment a : future) {
                a.setStatus(AppointmentStatus.CANCELLED);
                a.setCancellationReason("Empresa suspendida por la plataforma");
                a.setCancelledAt(TimezoneUtils.nowDateTimeFallback());
            }
            if (!future.isEmpty()) {
                appointmentRepository.saveAll(future);
            }
            cancelledCount = future.size();
        }

        String reason = request.getReason() != null ? request.getReason() : "";
        // ADMIN-01: logWithDetails serializes via ObjectMapper — prevents JSON injection via crafted
        // reason values (e.g. `reason", "injected": "` would corrupt the audit log raw-string format).
        adminAuditLogService.logWithDetails(admin, "SUSPEND_COMPANY", "COMPANY", companyId,
                Map.of("reason", reason, "cancelledAppointments", cancelledCount), ipAddress);

        return buildCompanyDetail(c);
    }

    @Override
    @Transactional
    public AdminCompanyDetailDTO reactivateCompany(Long companyId, UserAccount admin, String ipAddress) {
        Company c = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", "id", String.valueOf(companyId)));
        c.setIsActive(true);
        companyRepository.save(c);

        adminAuditLogService.log(admin, "REACTIVATE_COMPANY", "COMPANY", companyId, null, ipAddress);

        return buildCompanyDetail(c);
    }

    private AdminCompanyDetailDTO buildCompanyDetail(Company c) {
        List<Branch> branches = branchRepository.findByCompany(c);
        List<com.vinda.vinda.model.entity.Service> services = serviceRepository.findByCompany(c);
        List<ProfessionalProfile> professionals = professionalProfileRepository.findByCompany(c);

        long apptLast30 = appointmentRepository.countByCompanyAndDateAfter(c.getId(), LocalDate.now().minusDays(30));
        LocalDate lastActivityDate = appointmentRepository.findLastActivityDateByCompany(c.getId());

        boolean hasBranches = !branches.isEmpty();
        boolean hasServices = !services.isEmpty();
        boolean hasProfessionals = !professionals.isEmpty();
        boolean hasGenerated = appointmentRepository.countByCompanyAndDateAfter(c.getId(), LocalDate.of(2000, 1, 1)) > 0;

        List<AdminCompanyDetailDTO.AdminBranchSummaryDTO> branchDTOs = branches.stream()
                .map(b -> AdminCompanyDetailDTO.AdminBranchSummaryDTO.builder()
                        .id(b.getId()).name(b.getName()).isActive(b.getIsActive()).build())
                .collect(Collectors.toList());

        List<AdminCompanyDetailDTO.AdminServiceSummaryDTO> serviceDTOs = services.stream()
                .map(s -> AdminCompanyDetailDTO.AdminServiceSummaryDTO.builder()
                        .id(s.getId()).name(s.getName()).durationMinutes(s.getDurationMinutes()).isActive(s.getIsActive()).build())
                .collect(Collectors.toList());

        List<AdminCompanyDetailDTO.AdminProfessionalSummaryDTO> profDTOs = professionals.stream()
                .map(p -> AdminCompanyDetailDTO.AdminProfessionalSummaryDTO.builder()
                        .id(p.getId())
                        .fullName(p.getFullName())
                        .email(p.getUserAccount() != null ? p.getUserAccount().getEmail() : null)
                        .build())
                .collect(Collectors.toList());

        return AdminCompanyDetailDTO.builder()
                .id(c.getId())
                .name(c.getName())
                .legalName(c.getLegalName())
                .taxId(c.getTaxId())
                .category(c.getCategory())
                .subscriptionPlan(c.getSubscriptionPlan())
                .isActive(c.getIsActive())
                .isTemporarilyClosed(c.getIsTemporarilyClosed())
                .closureMessage(c.getClosureMessage())
                .visibleInPublicSearch(c.getVisibleInPublicSearch())
                .phone(c.getPhone())
                .contactEmail(c.getContactEmail())
                .websiteUrl(c.getWebsiteUrl())
                .createdAt(c.getCreatedAt())
                .branchCount(branches.size())
                .serviceCount(services.size())
                .professionalCount(professionals.size())
                .hasBranches(hasBranches)
                .hasServices(hasServices)
                .hasProfessionals(hasProfessionals)
                .hasGeneratedAppointments(hasGenerated)
                .appointmentsLast30Days(apptLast30)
                .lastActivityAt(lastActivityDate != null ? lastActivityDate.atStartOfDay() : null)
                .financialSummary(adminFinanceService.getCompanyFinancialSummary(c.getId()))
                .branches(branchDTOs)
                .services(serviceDTOs)
                .professionals(profDTOs)
                .build();
    }

    // ===== USERS =====

    @Override
    public Page<AdminUserListItemDTO> getUsers(String search, String role, String status, Pageable pageable) {
        // Refactor 2026-04-27: filtro admin de usuarios pasa de UserRole (5 valores) a
        // AccountRole (USER/ADMIN). Si el frontend manda nombres viejos (CLIENT, ADMINISTRATOR,
        // PROFESSIONAL, OWNER, SUPERVISOR), traducimos a la mejor aproximación o ignoramos.
        com.vinda.vinda.model.enums.AccountRole roleEnum = mapLegacyRole(role);
        Boolean isActive = null;
        Boolean emailVerified = null;

        if ("active".equalsIgnoreCase(status)) isActive = true;
        else if ("inactive".equalsIgnoreCase(status)) isActive = false;
        else if ("verified".equalsIgnoreCase(status)) emailVerified = true;
        else if ("unverified".equalsIgnoreCase(status)) emailVerified = false;

        Page<UserAccount> users = userAccountRepository.findAllForAdmin(roleEnum, isActive, emailVerified,
                nullIfBlank(search), pageable);

        return users.map(u -> AdminUserListItemDTO.builder()
                .id(u.getId())
                .email(u.getEmail())
                .fullName(u.getFullName())
                .role(u.getRole())
                .emailVerified(u.getEmailVerified())
                .isActive(u.getIsActive())
                .createdAt(u.getCreatedAt())
                .lastLoginAt(u.getLastLoginAt())
                .build());
    }

    @Override
    public AdminUserDetailDTO getUserDetail(Long userId) {
        UserAccount u = userAccountRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("UserAccount", "id", String.valueOf(userId)));

        List<UserRoleAssignment> assignments = userRoleAssignmentRepository.findByUserAccount(u);
        List<AdminUserDetailDTO.RoleAssignmentSummaryDTO> assignmentDTOs = assignments.stream()
                .map(a -> AdminUserDetailDTO.RoleAssignmentSummaryDTO.builder()
                        .companyId(a.getCompany() != null ? a.getCompany().getId() : null)
                        .companyName(a.getCompany() != null ? a.getCompany().getName() : null)
                        .role(a.getRole() != null ? a.getRole().name() : null)
                        .build())
                .collect(Collectors.toList());

        // Recent appointments via client profile
        List<AdminUserDetailDTO.AppointmentSummaryDTO> recentAppointments = List.of();
        // We query via native approach — for simplicity use client profile if exists
        // The ClientProfileRepository is not injected here to keep scope minimal;
        // returning empty list is safe — frontend can call the appointments endpoint directly.

        return AdminUserDetailDTO.builder()
                .id(u.getId())
                .email(u.getEmail())
                .fullName(u.getFullName())
                .role(u.getRole())
                .emailVerified(u.getEmailVerified())
                .emailVerifiedAt(u.getEmailVerifiedAt())
                .isActive(u.getIsActive())
                .createdAt(u.getCreatedAt())
                .lastLoginAt(u.getLastLoginAt())
                .roleAssignments(assignmentDTOs)
                .recentAppointments(recentAppointments)
                .build();
    }

    @Override
    @Transactional
    public AdminUserDetailDTO verifyEmail(Long userId, UserAccount admin, String ipAddress) {
        UserAccount u = userAccountRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("UserAccount", "id", String.valueOf(userId)));
        u.setEmailVerified(true);
        u.setEmailVerifiedAt(TimezoneUtils.nowDateTimeFallback());
        userAccountRepository.save(u);

        adminAuditLogService.log(admin, "VERIFY_EMAIL", "USER", userId, null, ipAddress);

        return getUserDetail(userId);
    }

    @Override
    @Transactional
    public AdminUserDetailDTO toggleActive(Long userId, UserAccount admin, String ipAddress) {
        // Prevent admin from deactivating their own account
        if (admin.getId().equals(userId)) {
            throw new IllegalArgumentException("No puedes desactivar tu propia cuenta de administrador");
        }

        UserAccount u = userAccountRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("UserAccount", "id", String.valueOf(userId)));
        boolean oldState = Boolean.TRUE.equals(u.getIsActive());
        u.setIsActive(!oldState);
        userAccountRepository.save(u);

        adminAuditLogService.log(admin, "TOGGLE_USER_ACTIVE", "USER", userId,
                String.format("{\"from\":%b,\"to\":%b}", oldState, !oldState), ipAddress);

        return getUserDetail(userId);
    }

    @Override
    @Transactional
    public void sendPasswordReset(Long userId, UserAccount admin, String ipAddress) {
        UserAccount u = userAccountRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("UserAccount", "id", String.valueOf(userId)));
        passwordResetService.requestReset(u.getEmail());

        adminAuditLogService.log(admin, "SEND_PASSWORD_RESET", "USER", userId, null, ipAddress);
    }

    // ===== APPOINTMENTS =====

    @Override
    public Page<AdminAppointmentListItemDTO> getAppointments(Long companyId, Long userId, String status,
                                                              String dateFrom, String dateTo,
                                                              boolean includeSoftDeleted, Pageable pageable) {
        AppointmentStatus statusEnum = (status != null && !status.isBlank())
                ? AppointmentStatus.valueOf(status.toUpperCase()) : null;
        LocalDate from = (dateFrom != null && !dateFrom.isBlank()) ? LocalDate.parse(dateFrom) : null;
        LocalDate to = (dateTo != null && !dateTo.isBlank()) ? LocalDate.parse(dateTo) : null;

        if (includeSoftDeleted) {
            // Native query — bypass @SQLRestriction
            java.sql.Date sqlFrom = from != null ? java.sql.Date.valueOf(from) : null;
            java.sql.Date sqlTo = to != null ? java.sql.Date.valueOf(to) : null;
            String statusStr = statusEnum != null ? statusEnum.name() : null;

            Page<Appointment> page = appointmentRepository.findAllForAdminIncludingSoftDeleted(
                    companyId, statusStr, sqlFrom, sqlTo, pageable);
            return page.map(this::toAppointmentListItem);
        } else {
            Page<Appointment> page = appointmentRepository.findAllForAdmin(
                    companyId, statusEnum, from, to, pageable);
            return page.map(this::toAppointmentListItem);
        }
    }

    private AdminAppointmentListItemDTO toAppointmentListItem(Appointment a) {
        String companyName = a.getCompany() != null ? a.getCompany().getName() : null;
        String professionalName = null;
        if (a.getProfessional() != null && a.getProfessional().getFullName() != null) {
            professionalName = a.getProfessional().getFullName();
        }
        String clientName = a.getClientName();
        if (clientName == null && a.getClient() != null) {
            clientName = a.getClient().getFullName();
        }
        String serviceName = a.getService() != null ? a.getService().getName() : null;

        return AdminAppointmentListItemDTO.builder()
                .id(a.getId())
                .companyName(companyName)
                .professionalName(professionalName)
                .clientName(clientName)
                .serviceName(serviceName)
                .date(a.getDate())
                .startTime(a.getStartTime())
                .endTime(a.getEndTime())
                .status(a.getStatus())
                .isActive(a.getIsActive())
                .createdAt(a.getCreatedAt())
                .build();
    }

    // ===== HEALTH =====

    @Override
    public AdminHealthDTO getHealth() {
        LocalDate today = LocalDate.now();
        LocalDate cutoff30 = today.minusDays(30);

        // 1. Inactive companies (no appointments in 30 days)
        List<Company> inactive = companyRepository.findInactiveCompanies(cutoff30);
        List<AdminHealthDTO.InactiveCompanyDTO> inactiveDTOs = inactive.stream().map(c -> {
            LocalDate lastActivity = appointmentRepository.findLastActivityDateByCompany(c.getId());
            long days = lastActivity != null
                    ? ChronoUnit.DAYS.between(lastActivity, today)
                    : ChronoUnit.DAYS.between(c.getCreatedAt().toLocalDate(), today);
            return AdminHealthDTO.InactiveCompanyDTO.builder()
                    .id(c.getId()).name(c.getName()).daysSinceLastAppointment(days).build();
        }).collect(Collectors.toList());

        // 2. Incomplete onboarding — batch fetch to avoid N+1 (4 queries total instead of 4×N)
        // ADMIN-ONLY: companyRepository.findAll() is intentionally cross-tenant here.
        // This method is only reachable via /api/admin/health which requires ADMINISTRATOR role.
        // Regular tenant endpoints always filter by companyId.
        List<Company> allCompanies = companyRepository.findAll();
        List<Long> allCompanyIds = allCompanies.stream().map(Company::getId).collect(Collectors.toList());

        Map<Long, Long> branchCountByCompany = toCountMap(branchRepository.countByCompanyIdIn(allCompanyIds));
        Map<Long, Long> serviceCountByCompany = toCountMap(serviceRepository.countByCompanyIdIn(allCompanyIds));
        Map<Long, Long> professionalCountByCompany = toCountMap(professionalProfileRepository.countByCompanyIdIn(allCompanyIds));
        Map<Long, Long> appointmentCountByCompany = toCountMap(appointmentRepository.countNonAvailableByCompanyIdIn(allCompanyIds));

        List<AdminHealthDTO.IncompleteOnboardingDTO> incompleteDTOs = new ArrayList<>();
        for (Company c : allCompanies) {
            List<String> missing = new ArrayList<>();
            if (branchCountByCompany.getOrDefault(c.getId(), 0L) == 0) missing.add("no_branches");
            if (serviceCountByCompany.getOrDefault(c.getId(), 0L) == 0) missing.add("no_services");
            if (professionalCountByCompany.getOrDefault(c.getId(), 0L) == 0) missing.add("no_professionals");
            if (appointmentCountByCompany.getOrDefault(c.getId(), 0L) == 0) missing.add("no_appointments_generated");
            if (!missing.isEmpty()) {
                incompleteDTOs.add(AdminHealthDTO.IncompleteOnboardingDTO.builder()
                        .id(c.getId()).name(c.getName()).missingSteps(missing).build());
            }
        }

        // 3. Stuck appointments
        List<Appointment> stuck = appointmentRepository.findStuckAppointments(today);
        List<AdminHealthDTO.StuckAppointmentDTO> stuckDTOs = stuck.stream().map(a -> {
            long days = ChronoUnit.DAYS.between(a.getDate(), today);
            return AdminHealthDTO.StuckAppointmentDTO.builder()
                    .id(a.getId())
                    .status(a.getStatus().name())
                    .date(a.getDate().toString())
                    .daysPending(days)
                    .build();
        }).collect(Collectors.toList());

        // 4. High cancellation rates
        List<Object[]> cancelData = appointmentRepository.getCancellationRateDataPerCompany(cutoff30);
        List<AdminHealthDTO.HighCancellationRateDTO> highCancelDTOs = new ArrayList<>();
        for (Object[] row : cancelData) {
            Long cId = row[0] instanceof Number ? ((Number) row[0]).longValue() : null;
            String cName = row[1] instanceof String ? (String) row[1] : String.valueOf(row[1]);
            long cancelled = row[2] instanceof Number ? ((Number) row[2]).longValue() : 0;
            long total = row[3] instanceof Number ? ((Number) row[3]).longValue() : 0;
            if (total > 0) {
                double rate = (double) cancelled / total;
                if (rate > 0.3) {
                    highCancelDTOs.add(AdminHealthDTO.HighCancellationRateDTO.builder()
                            .companyId(cId).companyName(cName).cancelRate(rate).period("last_30_days").build());
                }
            }
        }

        return AdminHealthDTO.builder()
                .inactiveCompanies(inactiveDTOs)
                .incompleteOnboarding(incompleteDTOs)
                .stuckAppointments(stuckDTOs)
                .highCancellationRates(highCancelDTOs)
                .build();
    }

    // ===== SEARCH =====

    @Override
    public AdminSearchResultDTO search(String q) {
        if (q == null || q.isBlank()) {
            return AdminSearchResultDTO.builder().users(List.of()).companies(List.of()).build();
        }
        Pageable top5 = PageRequest.of(0, 5);

        List<UserAccount> users = userAccountRepository.searchForAdmin(q, top5);
        List<Company> companies = companyRepository.searchForAdmin(q, top5);

        List<AdminSearchResultDTO.UserResult> userResults = users.stream()
                .map(u -> AdminSearchResultDTO.UserResult.builder()
                        .id(u.getId()).email(u.getEmail()).fullName(u.getFullName()).role(u.getRole()).build())
                .collect(Collectors.toList());

        List<AdminSearchResultDTO.CompanyResult> companyResults = companies.stream()
                .map(c -> AdminSearchResultDTO.CompanyResult.builder()
                        .id(c.getId()).name(c.getName()).plan(c.getSubscriptionPlan()).isActive(c.getIsActive()).build())
                .collect(Collectors.toList());

        return AdminSearchResultDTO.builder().users(userResults).companies(companyResults).build();
    }

    // ===== AUDIT LOG =====

    @Override
    public Page<AdminAuditLogDTO> getAuditLog(Pageable pageable) {
        return adminAuditLogRepository.findAllWithAdminUser(pageable)
                .map(entry -> AdminAuditLogDTO.builder()
                        .id(entry.getId())
                        .adminEmail(entry.getAdminUser() != null ? entry.getAdminUser().getEmail() : "system")
                        .action(entry.getAction())
                        .targetType(entry.getTargetType())
                        .targetId(entry.getTargetId())
                        .details(entry.getDetails())
                        .createdAt(entry.getCreatedAt())
                        .build());
    }

    // ===== HELPERS =====

    private String nullIfBlank(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }

    /**
     * Refactor 2026-04-27: maps legacy role-name strings (from frontend admin filters that
     * may still send "CLIENT", "ADMINISTRATOR", "PROFESSIONAL", etc) to {@link AccountRole}.
     * Pre-refactor we filtered users by 5-value UserRole; post-refactor only AccountRole
     * (USER/ADMIN) is on UserAccount.
     *
     * Mapping rules:
     *   - "USER" / "CLIENT" / "PROFESSIONAL" / "OWNER" / "SUPERVISOR" / null → USER (or null filter)
     *   - "ADMIN" / "ADMINISTRATOR" → ADMIN
     *   - blank/null → no filter (returns null)
     *
     * Frontend Fase 9 cleanup will eliminate the legacy values; until then, this keeps
     * the admin user-list working without 500 errors.
     */
    private AccountRole mapLegacyRole(String role) {
        if (role == null || role.isBlank()) return null;
        String r = role.trim().toUpperCase();
        if ("ADMIN".equals(r) || "ADMINISTRATOR".equals(r)) return AccountRole.ADMIN;
        if ("USER".equals(r) || "CLIENT".equals(r) || "PROFESSIONAL".equals(r)
                || "OWNER".equals(r) || "SUPERVISOR".equals(r)) return AccountRole.USER;
        return null; // unknown value → no filter, do not throw
    }

    /**
     * Parses status filter string to isActive boolean.
     * "active" → true, "inactive" → false, "closed" → maps to isActive, null → no filter.
     */
    private Boolean parseStatusFilter(String status) {
        if ("active".equalsIgnoreCase(status)) return true;
        if ("inactive".equalsIgnoreCase(status)) return false;
        // "closed" = isTemporarilyClosed — not handled here; filter by isActive only
        return null;
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────

    /**
     * Converts a List of Object[]{companyId, count} rows (from batch aggregate queries)
     * into a Map<companyId, count> for O(1) lookup inside loops.
     */
    private Map<Long, Long> toCountMap(List<Object[]> rows) {
        Map<Long, Long> map = new HashMap<>();
        for (Object[] row : rows) {
            Long cid = row[0] instanceof Number ? ((Number) row[0]).longValue() : null;
            Long cnt = row[1] instanceof Number ? ((Number) row[1]).longValue() : 0L;
            if (cid != null) map.put(cid, cnt);
        }
        return map;
    }
}
