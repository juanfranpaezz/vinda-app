package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.stats.*;
import com.vinda.vinda.model.enums.StatsPeriod;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.CompanyStatsService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/owner/companies/{companyId}/stats")
@RequiredArgsConstructor
// D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
public class OwnerStatsController {

    private final CompanyStatsService statsService;
    private final UserCompanyContextService userCompanyContextService;
    private final UserAccountService userAccountService;
    private final SecurityUtils securityUtils;

    @GetMapping("/summary")
    public ResponseEntity<StatsSummaryDTO> getSummary(
            @PathVariable Long companyId,
            @RequestParam(defaultValue = "THIS_MONTH") StatsPeriod period,
            @RequestParam(required = false) Long branchId) {
        resolveAndValidate(companyId);
        return ResponseEntity.ok(statsService.getSummary(companyId, period, branchId));
    }

    @GetMapping("/appointments-over-time")
    public ResponseEntity<List<DailyCountDTO>> getAppointmentsOverTime(
            @PathVariable Long companyId,
            @RequestParam(defaultValue = "THIS_MONTH") StatsPeriod period,
            @RequestParam(required = false) Long branchId) {
        resolveAndValidate(companyId);
        return ResponseEntity.ok(statsService.getAppointmentsOverTime(companyId, period, branchId));
    }

    @GetMapping("/top-services")
    public ResponseEntity<List<ServiceStatDTO>> getTopServices(
            @PathVariable Long companyId,
            @RequestParam(defaultValue = "THIS_MONTH") StatsPeriod period,
            @RequestParam(required = false) Long branchId,
            @RequestParam(defaultValue = "5") int limit) {
        resolveAndValidate(companyId);
        return ResponseEntity.ok(statsService.getTopServices(companyId, period, branchId, limit));
    }

    @GetMapping("/professional-performance")
    public ResponseEntity<List<ProfessionalStatDTO>> getProfessionalPerformance(
            @PathVariable Long companyId,
            @RequestParam(defaultValue = "THIS_MONTH") StatsPeriod period,
            @RequestParam(required = false) Long branchId) {
        resolveAndValidate(companyId);
        return ResponseEntity.ok(statsService.getProfessionalPerformance(companyId, period, branchId));
    }

    /**
     * Returns whether the company has any future active slots (AVAILABLE or booked).
     * Used by the owner dashboard banner to avoid false positives on new businesses.
     */
    @GetMapping("/has-future-slots")
    public ResponseEntity<Boolean> hasFutureSlots(@PathVariable Long companyId) {
        resolveAndValidate(companyId);
        boolean hasSlots = statsService.hasFutureSlots(companyId);
        return ResponseEntity.ok(hasSlots);
    }

    /**
     * Returns the professionals who have booked appointments today.
     * Used by the owner dashboard "working today" panel (MIS-007).
     */
    @GetMapping("/professionals-today")
    public ResponseEntity<java.util.List<com.vinda.vinda.model.dto.stats.ProfessionalTodayDTO>> getProfessionalsWorkingToday(
            @PathVariable Long companyId) {
        resolveAndValidate(companyId);
        return ResponseEntity.ok(statsService.getProfessionalsWorkingToday(companyId));
    }

    /**
     * Returns the count of appointments awaiting manual approval (PV-19).
     * Includes PENDING_APPROVAL (strike limit) and EMERGENCY_PENDING (last-minute bookings).
     * Used by the owner dashboard badge.
     */
    @GetMapping("/pending-approvals-count")
    public ResponseEntity<Long> getPendingApprovalsCount(@PathVariable Long companyId) {
        resolveAndValidate(companyId);
        return ResponseEntity.ok(statsService.countPendingApprovals(companyId));
    }

    private Company resolveAndValidate(Long companyId) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) throw new IllegalStateException("Usuario no autenticado");
        UserAccount user = userAccountService.findById(userId);
        // Allow both OWNER and SUPERVISOR to access stats
        List<Company> ownerCompanies = userCompanyContextService.getCompaniesByRole(user, UserRole.OWNER);
        List<Company> supervisorCompanies = userCompanyContextService.getCompaniesByRole(user, UserRole.SUPERVISOR);
        return java.util.stream.Stream.concat(ownerCompanies.stream(), supervisorCompanies.stream())
                .filter(c -> c.getId().equals(companyId))
                .findFirst()
                .orElseThrow(() -> new AccessDeniedException("No tenés permiso para ver estadísticas de esta empresa"));
    }
}
