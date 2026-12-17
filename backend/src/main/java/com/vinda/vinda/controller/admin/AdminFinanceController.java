package com.vinda.vinda.controller.admin;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.admin.AdminCompanyRevenueDTO;
import com.vinda.vinda.model.dto.admin.AdminFinanceHealthDTO;
import com.vinda.vinda.model.dto.admin.AdminFinanceStatsDTO;
import com.vinda.vinda.model.enums.StatsPeriod;
import com.vinda.vinda.service.AdminFinanceService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin financial intelligence endpoints.
 *
 * All endpoints require ADMINISTRATOR role.
 * Data is cross-company (no companyId filter) — VINDA platform view only.
 *
 * Phase A: built on existing appointment payment data (isPaid, paidAmount).
 * Phase B/C (expenses, employee payments) require the Owner Finance module.
 */
@RestController
@RequestMapping("/api/admin/finance")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_ADMIN)
public class AdminFinanceController {

    private final AdminFinanceService adminFinanceService;

    /**
     * Platform-wide financial statistics for a given period.
     *
     * GET /api/admin/finance/stats?period=THIS_MONTH
     *
     * period: TODAY | THIS_WEEK | THIS_MONTH | LAST_3_MONTHS (default: THIS_MONTH)
     */
    @GetMapping("/stats")
    public ResponseEntity<AdminFinanceStatsDTO> getStats(
            @RequestParam(defaultValue = "THIS_MONTH") StatsPeriod period) {
        return ResponseEntity.ok(adminFinanceService.getFinanceStats(period));
    }

    /**
     * Paginated per-company revenue breakdown for a given period.
     * Sorted by revenue descending by default.
     *
     * GET /api/admin/finance/companies?period=THIS_MONTH&page=0&size=20
     */
    @GetMapping("/companies")
    public ResponseEntity<Page<AdminCompanyRevenueDTO>> getCompanyRevenues(
            @RequestParam(defaultValue = "THIS_MONTH") StatsPeriod period,
            @PageableDefault(size = 20, sort = "totalRevenue", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(adminFinanceService.getCompanyRevenues(period, pageable));
    }

    /**
     * Financial health signals across the platform.
     * Surfaces: declining revenue, zero-revenue companies, low payment adoption, missing MP integrations.
     *
     * GET /api/admin/finance/health
     *
     * Note: always uses the last 30 days as the analysis window (not parameterized).
     */
    @GetMapping("/health")
    public ResponseEntity<AdminFinanceHealthDTO> getFinanceHealth() {
        return ResponseEntity.ok(adminFinanceService.getFinanceHealth());
    }
}
