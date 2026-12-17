package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.stats.*;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.StatsPeriod;
import com.vinda.vinda.repository.AppointmentRatingRepository;
import com.vinda.vinda.repository.AppointmentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CompanyStatsService {

    private final AppointmentRepository appointmentRepository;
    private final AppointmentRatingRepository ratingRepository;

    public StatsSummaryDTO getSummary(Long companyId, StatsPeriod period, Long branchId) {
        LocalDate[] current = dateRange(period);
        LocalDate[] prev = previousRange(period, current);

        long completed = count(companyId, AppointmentStatus.COMPLETED, current, branchId);
        long cancelled = count(companyId, AppointmentStatus.CANCELLED, current, branchId);
        long noShow    = count(companyId, AppointmentStatus.NO_SHOW, current, branchId);
        long scheduled = appointmentRepository.countScheduledByCompanyAndDateBetween(companyId, current[0], current[1], branchId);
        long clients   = appointmentRepository.countUniqueClientsByCompanyAndDateBetween(companyId, current[0], current[1], branchId);
        BigDecimal income = appointmentRepository.sumIncomeByCompanyAndDateBetween(companyId, current[0], current[1], branchId);

        long prevCompleted = count(companyId, AppointmentStatus.COMPLETED, prev, branchId);
        long prevCancelled = count(companyId, AppointmentStatus.CANCELLED, prev, branchId);
        long prevClients   = appointmentRepository.countUniqueClientsByCompanyAndDateBetween(companyId, prev[0], prev[1], branchId);
        BigDecimal prevIncome = appointmentRepository.sumIncomeByCompanyAndDateBetween(companyId, prev[0], prev[1], branchId);

        double completionRate = scheduled > 0 ? (completed * 100.0 / scheduled) : 0;

        return StatsSummaryDTO.builder()
                .completedCount(completed)
                .cancelledCount(cancelled)
                .noShowCount(noShow)
                .totalScheduled(scheduled)
                .completionRate(Math.round(completionRate * 10) / 10.0)
                .uniqueClients(clients)
                .registeredIncome(income != null ? income : BigDecimal.ZERO)
                .deltaCompletedPercent(delta(completed, prevCompleted))
                .deltaCancelledPercent(delta(cancelled, prevCancelled))
                .deltaClientsPercent(delta(clients, prevClients))
                .deltaIncomePercent(deltaBd(income, prevIncome))
                .build();
    }

    public List<DailyCountDTO> getAppointmentsOverTime(Long companyId, StatsPeriod period, Long branchId) {
        LocalDate[] range = dateRange(period);
        List<Object[]> raw = appointmentRepository.countPerDayByCompanyAndDateBetween(companyId, range[0], range[1], branchId);
        Map<LocalDate, Long> byDate = new LinkedHashMap<>();
        for (Object[] row : raw) {
            byDate.put((LocalDate) row[0], ((Number) row[1]).longValue());
        }
        List<DailyCountDTO> result = new ArrayList<>();
        for (LocalDate d = range[0]; !d.isAfter(range[1]); d = d.plusDays(1)) {
            result.add(new DailyCountDTO(d, byDate.getOrDefault(d, 0L)));
        }
        return result;
    }

    public List<ServiceStatDTO> getTopServices(Long companyId, StatsPeriod period, Long branchId, int limit) {
        LocalDate[] range = dateRange(period);
        List<Object[]> raw = appointmentRepository.topServicesByCompanyAndDateBetween(companyId, range[0], range[1], branchId);
        return raw.stream()
                .limit(limit)
                .map(r -> new ServiceStatDTO(
                        ((Number) r[0]).longValue(),
                        (String) r[1],
                        ((Number) r[2]).longValue(),
                        r[3] instanceof BigDecimal ? (BigDecimal) r[3] : new BigDecimal(r[3].toString())))
                .collect(Collectors.toList());
    }

    public List<ProfessionalStatDTO> getProfessionalPerformance(Long companyId, StatsPeriod period, Long branchId) {
        LocalDate[] range = dateRange(period);
        List<Object[]> raw = appointmentRepository.professionalPerformanceByCompanyAndDateBetween(companyId, range[0], range[1], branchId);
        return raw.stream().map(r -> {
            Long profId = ((Number) r[0]).longValue();
            Double avg = null;
            try {
                avg = ratingRepository.getAverageProfessionalRating(profId);
            } catch (Exception ignored) { }
            return new ProfessionalStatDTO(
                    profId,
                    (String) r[1],
                    ((Number) r[2]).longValue(),
                    ((Number) r[3]).longValue(),
                    ((Number) r[4]).longValue(),
                    avg);
        }).collect(Collectors.toList());
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private long count(Long companyId, AppointmentStatus status, LocalDate[] range, Long branchId) {
        return appointmentRepository.countByCompanyAndStatusAndDateBetween(companyId, status, range[0], range[1], branchId);
    }

    public static LocalDate[] dateRange(StatsPeriod period) {
        LocalDate today = LocalDate.now();
        return switch (period) {
            case TODAY -> new LocalDate[]{today, today};
            case THIS_WEEK -> new LocalDate[]{today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), today};
            case THIS_MONTH -> new LocalDate[]{today.withDayOfMonth(1), today};
            case LAST_3_MONTHS -> new LocalDate[]{today.minusMonths(2).withDayOfMonth(1), today};
        };
    }

    public static LocalDate[] previousRange(StatsPeriod period, LocalDate[] current) {
        long days = current[0].until(current[1]).getDays() + 1;
        return switch (period) {
            case TODAY -> {
                LocalDate y = current[0].minusDays(1);
                yield new LocalDate[]{y, y};
            }
            case THIS_WEEK -> {
                LocalDate s = current[0].minusWeeks(1);
                yield new LocalDate[]{s, s.plusDays(days - 1)};
            }
            case THIS_MONTH -> {
                LocalDate s = current[0].minusMonths(1);
                LocalDate e = s.plusDays(Math.min(days, s.lengthOfMonth()) - 1);
                yield new LocalDate[]{s, e};
            }
            case LAST_3_MONTHS -> {
                LocalDate s = current[0].minusMonths(3);
                yield new LocalDate[]{s, s.plusDays(days - 1)};
            }
        };
    }

    /**
     * Returns true if the company has any future slots (AVAILABLE, CONFIRMED, or PENDING).
     * Used by the owner dashboard banner to avoid showing a false warning on new businesses
     * that have configured schedules but have no booked appointments yet.
     */
    public boolean hasFutureSlots(Long companyId) {
        long count = appointmentRepository.countFutureActiveSlotsForCompany(companyId, LocalDate.now());
        return count > 0;
    }

    /**
     * Count appointments pending manual approval (PENDING_APPROVAL + EMERGENCY_PENDING) for a company.
     * Used by the owner dashboard badge (PV-19).
     */
    public long countPendingApprovals(Long companyId) {
        return appointmentRepository.countPendingApprovalsByCompany(companyId, LocalDate.now());
    }

    /**
     * Returns the list of professionals who have at least one booked appointment today for the given company.
     * Used by the owner dashboard "working today" panel (MIS-007).
     */
    public List<ProfessionalTodayDTO> getProfessionalsWorkingToday(Long companyId) {
        LocalDate today = LocalDate.now();
        List<Object[]> rows = appointmentRepository.findProfessionalsWorkingToday(companyId, today);
        return rows.stream()
                .map(r -> new ProfessionalTodayDTO(
                        ((Number) r[0]).longValue(),
                        (String) r[1],
                        ((Number) r[2]).intValue()))
                .collect(Collectors.toList());
    }

    private static Double delta(long current, long previous) {
        if (previous == 0) return current > 0 ? null : null;
        return Math.round((current - previous) * 1000.0 / previous) / 10.0;
    }

    private static Double deltaBd(BigDecimal current, BigDecimal previous) {
        BigDecimal c = current != null ? current : BigDecimal.ZERO;
        BigDecimal p = previous != null ? previous : BigDecimal.ZERO;
        if (p.compareTo(BigDecimal.ZERO) == 0) return null;
        return c.subtract(p).multiply(BigDecimal.valueOf(100))
                .divide(p, 1, RoundingMode.HALF_UP).doubleValue();
    }
}
