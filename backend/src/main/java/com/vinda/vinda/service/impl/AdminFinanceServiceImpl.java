package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.admin.AdminCompanyDetailDTO;
import com.vinda.vinda.model.dto.admin.AdminCompanyRevenueDTO;
import com.vinda.vinda.model.dto.admin.AdminFinanceHealthDTO;
import com.vinda.vinda.model.dto.admin.AdminFinanceStatsDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.StatsPeriod;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ClientCreditPackageRepository;
import com.vinda.vinda.repository.ClientMembershipRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.PaymentIntegrationRepository;
import com.vinda.vinda.service.AdminFinanceService;
import com.vinda.vinda.service.CompanyStatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Implementation of AdminFinanceService.
 *
 * Phase A: aggregates data exclusively from existing Appointment payment fields
 * (isPaid, paidAmount, manualPaymentMethod) plus membership/credit/integration tables.
 *
 * All queries in this service are cross-company (no companyId filter) and must only
 * be invoked from ADMINISTRATOR-secured endpoints.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminFinanceServiceImpl implements AdminFinanceService {

    private final AppointmentRepository appointmentRepository;
    private final CompanyRepository companyRepository;
    private final PaymentIntegrationRepository paymentIntegrationRepository;
    private final ClientMembershipRepository clientMembershipRepository;
    private final ClientCreditPackageRepository clientCreditPackageRepository;

    // Low payment adoption threshold: companies where <10% of appointments are paid
    private static final double LOW_PAYMENT_RATE_THRESHOLD = 0.10;
    // Minimum appointments in period to be considered for low-adoption signal
    private static final int MIN_APPOINTMENTS_FOR_ADOPTION_CHECK = 5;

    // ── Public API ────────────────────────────────────────────────────────────

    @Override
    public AdminFinanceStatsDTO getFinanceStats(StatsPeriod period) {
        LocalDate[] current = CompanyStatsService.dateRange(period);
        LocalDate[] prev = CompanyStatsService.previousRange(period, current);

        BigDecimal gmv = safe(appointmentRepository.sumPlatformGMV(current[0], current[1]));
        BigDecimal prevGmv = safe(appointmentRepository.sumPlatformGMV(prev[0], prev[1]));

        long companiesWithRev = appointmentRepository.countCompaniesWithRevenue(current[0], current[1]);
        long activeCompanies = companyRepository.countByIsActiveTrue();
        long totalCompanies = companyRepository.count();

        // Payment method breakdown (platform-wide)
        List<Object[]> methodRows = appointmentRepository.sumPlatformGMVByPaymentMethod(current[0], current[1]);
        Map<String, BigDecimal> revenueByMethod = buildMethodMap(methodRows);

        // Membership and credit indicators (MRR proxy)
        long activeMemberships = clientMembershipRepository.countActiveMemberships();
        long activeCredits = clientCreditPackageRepository.countActiveCreditsPackages(LocalDate.now());

        // MP adoption
        long mpCompanies = paymentIntegrationRepository.countCompaniesWithActiveIntegration();

        BigDecimal avgRevenue = companiesWithRev > 0
                ? gmv.divide(BigDecimal.valueOf(companiesWithRev), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        return AdminFinanceStatsDTO.builder()
                .platformGMV(gmv)
                .platformGMVPrevPeriod(prevGmv)
                .deltaGMVPercent(deltaBd(gmv, prevGmv))
                .companiesWithRevenue(companiesWithRev)
                .companiesWithZeroRevenue(Math.max(0, activeCompanies - companiesWithRev))
                .avgRevenuePerCompany(avgRevenue)
                .revenueByPaymentMethod(revenueByMethod)
                .activeMemberships(activeMemberships)
                .activeCreditPackages(activeCredits)
                .companiesWithMPIntegration(mpCompanies)
                .totalCompanies(totalCompanies)
                .build();
    }

    @Override
    public Page<AdminCompanyRevenueDTO> getCompanyRevenues(StatsPeriod period, Pageable pageable) {
        LocalDate[] current = CompanyStatsService.dateRange(period);
        LocalDate[] prev = CompanyStatsService.previousRange(period, current);

        // Fetch all companies with appointment data (current + prev periods)
        List<Object[]> currentRows = appointmentRepository.revenuePerCompany(current[0], current[1]);
        List<Object[]> prevRows = appointmentRepository.revenuePerCompany(prev[0], prev[1]);

        // Build prev-period lookup: companyId -> prevRevenue
        Map<Long, BigDecimal> prevRevenueMap = new LinkedHashMap<>();
        for (Object[] row : prevRows) {
            Long cid = toLong(row[0]);
            BigDecimal rev = toBigDecimal(row[3]);
            prevRevenueMap.put(cid, rev);
        }

        // ADMIN-ONLY: This intentionally queries across all tenants.
        // The endpoint is secured with @PreAuthorize(SecurityRoles.IS_ADMIN) (post-refactor 2026-04-27).
        // WARNING: Never expose this method to OWNER or lower roles without adding companyId filter.
        assertAdministratorContext();

        // ADMIN-ONLY: This intentionally aggregates across all tenants. Access is protected by
        // @PreAuthorize(SecurityRoles.IS_ADMIN) on AdminFinanceController (class-level).
        // WAVE-B4 fix CAT09-P-014 (audit 2026-04-25): projection query (only ids) — was findAll() loading
        // full PaymentIntegration entities + cascading lazy loads on every admin dashboard hit.
        Set<Long> mpCompanyIds = new java.util.HashSet<>(paymentIntegrationRepository.findCompanyIdsWithActiveIntegration());

        // Batch fetch last paid appointment dates — avoids N+1 (1 query instead of 1 per company)
        List<Long> currentCompanyIds = currentRows.stream()
                .map(row -> toLong(row[0]))
                .filter(cid -> cid != null)
                .collect(Collectors.toList());
        Map<Long, LocalDate> lastPaidDateMap = new java.util.HashMap<>();
        if (!currentCompanyIds.isEmpty()) {
            for (Object[] row : appointmentRepository.findLastPaidAppointmentDateBatch(currentCompanyIds)) {
                Long cid = toLong(row[0]);
                LocalDate date = row[1] != null ? (LocalDate) row[1] : null;
                if (cid != null) lastPaidDateMap.put(cid, date);
            }
        }

        List<AdminCompanyRevenueDTO> all = new ArrayList<>();
        for (Object[] row : currentRows) {
            Long cid = toLong(row[0]);
            String cname = (String) row[1];
            String plan = row[2] != null ? row[2].toString() : null;
            BigDecimal rev = toBigDecimal(row[3]);
            long paidCount = toLongValue(row[4]);
            long totalCount = toLongValue(row[5]);
            BigDecimal prevRev = prevRevenueMap.getOrDefault(cid, BigDecimal.ZERO);

            LocalDate lastPaidDate = lastPaidDateMap.get(cid);

            all.add(AdminCompanyRevenueDTO.builder()
                    .companyId(cid)
                    .companyName(cname)
                    .subscriptionPlan(plan)
                    .totalRevenue(rev)
                    .prevPeriodRevenue(prevRev)
                    .deltaRevenuePercent(deltaBd(rev, prevRev))
                    .paidAppointments(paidCount)
                    .totalAppointments(totalCount)
                    .hasMPIntegration(mpCompanyIds.contains(cid))
                    .lastPaidAppointmentDate(lastPaidDate)
                    .build());
        }

        // Manual pagination (query returns all, we page in memory — acceptable for <200 companies)
        int start = (int) pageable.getOffset();
        int end = Math.min(start + pageable.getPageSize(), all.size());
        List<AdminCompanyRevenueDTO> page = start >= all.size() ? List.of() : all.subList(start, end);
        return new PageImpl<>(page, pageable, all.size());
    }

    @Override
    public AdminFinanceHealthDTO getFinanceHealth() {
        LocalDate now = LocalDate.now();
        LocalDate thirtyDaysAgo = now.minusDays(30);
        LocalDate sixtyDaysAgo = now.minusDays(60);

        // -- Declining revenue: compare current 30-day period vs previous 30-day period --
        List<Object[]> currentRows = appointmentRepository.revenuePerCompany(thirtyDaysAgo, now);
        List<Object[]> prevRows = appointmentRepository.revenuePerCompany(sixtyDaysAgo, thirtyDaysAgo.minusDays(1));

        Map<Long, BigDecimal> prevRevenueMap = new LinkedHashMap<>();
        for (Object[] row : prevRows) {
            prevRevenueMap.put(toLong(row[0]), toBigDecimal(row[3]));
        }

        List<AdminFinanceHealthDTO.DecliningRevenueDTO> declining = new ArrayList<>();
        List<AdminFinanceHealthDTO.ZeroRevenueCompanyDTO> zeroRevenue = new ArrayList<>();
        List<AdminFinanceHealthDTO.LowPaymentAdoptionDTO> lowAdoption = new ArrayList<>();

        // Build set of company IDs that appeared in the current period's appointment data
        Set<Long> companiesWithActivity = currentRows.stream()
                .map(r -> toLong(r[0]))
                .collect(Collectors.toSet());

        for (Object[] row : currentRows) {
            Long cid = toLong(row[0]);
            String cname = (String) row[1];
            String plan = row[2] != null ? row[2].toString() : null;
            BigDecimal currentRev = toBigDecimal(row[3]);
            long paidCount = toLongValue(row[4]);
            long totalCount = toLongValue(row[5]);
            BigDecimal prevRev = prevRevenueMap.getOrDefault(cid, BigDecimal.ZERO);

            // Declining revenue: had revenue before, now lower
            if (prevRev.compareTo(BigDecimal.ZERO) > 0 && currentRev.compareTo(prevRev) < 0) {
                Double declinePercent = deltaBd(currentRev, prevRev);
                declining.add(AdminFinanceHealthDTO.DecliningRevenueDTO.builder()
                        .companyId(cid)
                        .companyName(cname)
                        .currentPeriodRevenue(currentRev)
                        .previousPeriodRevenue(prevRev)
                        .declinePercent(declinePercent)
                        .build());
            }

            // Zero revenue: has appointment activity but $0 income
            if (currentRev.compareTo(BigDecimal.ZERO) == 0 && totalCount > 0) {
                LocalDate lastPaid = appointmentRepository.findLastPaidAppointmentDate(cid);
                long daysSincePaid = lastPaid != null
                        ? ChronoUnit.DAYS.between(lastPaid, now)
                        : -1L;
                zeroRevenue.add(AdminFinanceHealthDTO.ZeroRevenueCompanyDTO.builder()
                        .companyId(cid)
                        .companyName(cname)
                        .subscriptionPlan(plan)
                        .daysSinceLastPaidAppointment(daysSincePaid)
                        .totalAppointmentsLast30Days(totalCount)
                        .build());
            }

            // Low payment adoption: >5 appointments but <10% paid
            if (totalCount >= MIN_APPOINTMENTS_FOR_ADOPTION_CHECK) {
                double rate = totalCount > 0 ? (double) paidCount / totalCount : 0.0;
                if (rate < LOW_PAYMENT_RATE_THRESHOLD) {
                    lowAdoption.add(AdminFinanceHealthDTO.LowPaymentAdoptionDTO.builder()
                            .companyId(cid)
                            .companyName(cname)
                            .appointmentsLast30Days(totalCount)
                            .paidAppointmentsLast30Days(paidCount)
                            .paymentRate(Math.round(rate * 1000.0) / 1000.0) // 3 decimal places
                            .build());
                }
            }
        }

        // -- Missing MP integration: paid plans (ASISTENTE/SECRETARIA/OFICINA) without active MP --
        List<Company> missingMpCompanies = paymentIntegrationRepository.findCompaniesWithoutMPIntegration();
        List<AdminFinanceHealthDTO.MissingMPIntegrationDTO> missingMP = missingMpCompanies.stream()
                .map(c -> AdminFinanceHealthDTO.MissingMPIntegrationDTO.builder()
                        .companyId(c.getId())
                        .companyName(c.getName())
                        .subscriptionPlan(c.getSubscriptionPlan() != null ? c.getSubscriptionPlan().name() : null)
                        .build())
                .collect(Collectors.toList());

        return AdminFinanceHealthDTO.builder()
                .decliningRevenue(declining)
                .zeroRevenueCompanies(zeroRevenue)
                .lowPaymentAdoption(lowAdoption)
                .missingMPIntegration(missingMP)
                .build();
    }

    @Override
    public AdminCompanyDetailDTO.AdminCompanyFinancialSummaryDTO getCompanyFinancialSummary(Long companyId) {
        LocalDate now = LocalDate.now();
        LocalDate thirtyDaysAgo = now.minusDays(30);
        LocalDate sixtyDaysAgo = now.minusDays(60);

        BigDecimal rev30 = safe(appointmentRepository.sumIncomeByCompanyAndDateBetween(
                companyId, thirtyDaysAgo, now, null));
        BigDecimal revPrev30 = safe(appointmentRepository.sumIncomeByCompanyAndDateBetween(
                companyId, sixtyDaysAgo, thirtyDaysAgo.minusDays(1), null));

        long paid30 = appointmentRepository.countPaidByCompanyAndDateBetween(companyId, thirtyDaysAgo, now);
        long total30 = appointmentRepository.countTotalByCompanyAndDateBetween(companyId, thirtyDaysAgo, now);
        double paymentRate = total30 > 0 ? Math.round((double) paid30 / total30 * 1000.0) / 1000.0 : 0.0;

        List<Object[]> methodRows = appointmentRepository.revenueByPaymentMethodForCompany(
                companyId, thirtyDaysAgo, now);
        Map<String, BigDecimal> revenueByMethod = buildMethodMap(methodRows);

        boolean hasMp = paymentIntegrationRepository.hasActiveIntegrationForCompany(companyId);

        return AdminCompanyDetailDTO.AdminCompanyFinancialSummaryDTO.builder()
                .revenueLast30Days(rev30)
                .revenuePrev30Days(revPrev30)
                .deltaRevenuePercent(deltaBd(rev30, revPrev30))
                .paidAppointmentsLast30Days(paid30)
                .totalAppointmentsLast30Days(total30)
                .paymentRate(paymentRate)
                .revenueByMethod(revenueByMethod)
                .hasMPIntegration(hasMp)
                .mpIntegrationDate(null) // PaymentIntegration entity has no createdAt exposed yet
                // Owner Finance module fields — null until that module exists
                .totalExpensesLast30Days(null)
                .netProfitLast30Days(null)
                .pendingEmployeePayments(null)
                .build();
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    /**
     * Defensive check: verifies the current SecurityContext has ROLE_ADMIN.
     * All methods in this service are cross-tenant (no companyId filter) and MUST
     * only be invoked from ADMIN-secured endpoints.
     *
     * D2-cont-2 Bloque 3 (2026-04-28): migrado ROLE_ADMINISTRATOR → ROLE_ADMIN.
     * Refactor 2026-04-27 cambió el authority emitido por JwtAuthenticationFilter
     * de ROLE_ADMINISTRATOR a ROLE_ADMIN. El chequeo defensivo viejo lanzaba
     * SecurityException incluso para ADMINs legítimos → endpoints AdminFinance
     * (revenue per company, MRR, churn) ROMPÍAN para ADMIN. Bug latente del refactor.
     */
    private static void assertAdministratorContext() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new SecurityException("AdminFinanceService requires authenticated ADMIN context");
        }
        boolean isAdmin = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(a -> a.equals("ROLE_ADMIN"));
        if (!isAdmin) {
            throw new SecurityException("AdminFinanceService is restricted to ADMIN role");
        }
    }

    private static BigDecimal safe(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    private static Long toLong(Object val) {
        if (val == null) return null;
        return ((Number) val).longValue();
    }

    private static long toLongValue(Object val) {
        if (val == null) return 0L;
        return ((Number) val).longValue();
    }

    private static BigDecimal toBigDecimal(Object val) {
        if (val == null) return BigDecimal.ZERO;
        if (val instanceof BigDecimal) return (BigDecimal) val;
        return new BigDecimal(val.toString());
    }

    private static Map<String, BigDecimal> buildMethodMap(List<Object[]> rows) {
        Map<String, BigDecimal> map = new LinkedHashMap<>();
        for (Object[] row : rows) {
            String method = row[0] != null ? row[0].toString() : "UNKNOWN";
            BigDecimal amount = toBigDecimal(row[1]);
            map.put(method, amount);
        }
        return map;
    }

    /**
     * Delta percentage: ((current - prev) / prev) * 100.
     * Returns null when there is no previous data (avoids division by zero and infinite "growth").
     */
    private static Double deltaBd(BigDecimal current, BigDecimal previous) {
        BigDecimal c = current != null ? current : BigDecimal.ZERO;
        BigDecimal p = previous != null ? previous : BigDecimal.ZERO;
        if (p.compareTo(BigDecimal.ZERO) == 0) return null;
        return c.subtract(p)
                .multiply(BigDecimal.valueOf(100))
                .divide(p, 1, RoundingMode.HALF_UP)
                .doubleValue();
    }
}
