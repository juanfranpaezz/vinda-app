package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.stats.DailyCountDTO;
import com.vinda.vinda.model.dto.stats.ProfessionalStatDTO;
import com.vinda.vinda.model.dto.stats.ServiceStatDTO;
import com.vinda.vinda.model.dto.stats.StatsSummaryDTO;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.StatsPeriod;
import com.vinda.vinda.repository.AppointmentRatingRepository;
import com.vinda.vinda.repository.AppointmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CompanyStatsServiceTest {

    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private AppointmentRatingRepository ratingRepository;

    private CompanyStatsService service;

    @BeforeEach
    void setUp() {
        service = new CompanyStatsService(appointmentRepository, ratingRepository);
    }

    @Test
    @DisplayName("previousRange TODAY: día anterior al actual")
    void previousRange_today_yieldsPreviousDay() {
        LocalDate[] current = {LocalDate.of(2025, 6, 15), LocalDate.of(2025, 6, 15)};
        LocalDate[] prev = CompanyStatsService.previousRange(StatsPeriod.TODAY, current);
        assertThat(prev[0]).isEqualTo(LocalDate.of(2025, 6, 14));
        assertThat(prev[1]).isEqualTo(LocalDate.of(2025, 6, 14));
    }

    @Test
    @DisplayName("getSummary: agrega métricas y completionRate cuando hay scheduled")
    void getSummary_completionRateAndDeltas() {
        lenient().when(appointmentRepository.countByCompanyAndStatusAndDateBetween(
                anyLong(), any(AppointmentStatus.class), any(), any(), any()))
                .thenReturn(0L);
        when(appointmentRepository.countByCompanyAndStatusAndDateBetween(
                eq(7L), eq(AppointmentStatus.COMPLETED), any(), any(), eq(null)))
                .thenReturn(4L);
        when(appointmentRepository.countByCompanyAndStatusAndDateBetween(
                eq(7L), eq(AppointmentStatus.CANCELLED), any(), any(), eq(null)))
                .thenReturn(1L);
        when(appointmentRepository.countByCompanyAndStatusAndDateBetween(
                eq(7L), eq(AppointmentStatus.NO_SHOW), any(), any(), eq(null)))
                .thenReturn(0L);
        when(appointmentRepository.countScheduledByCompanyAndDateBetween(eq(7L), any(), any(), eq(null)))
                .thenReturn(10L);
        when(appointmentRepository.countUniqueClientsByCompanyAndDateBetween(eq(7L), any(), any(), eq(null)))
                .thenReturn(3L);
        when(appointmentRepository.sumIncomeByCompanyAndDateBetween(eq(7L), any(), any(), eq(null)))
                .thenReturn(new BigDecimal("100.50"));

        StatsSummaryDTO s = service.getSummary(7L, StatsPeriod.THIS_MONTH, null);

        assertThat(s.getCompletedCount()).isEqualTo(4L);
        assertThat(s.getCancelledCount()).isEqualTo(1L);
        assertThat(s.getNoShowCount()).isEqualTo(0L);
        assertThat(s.getTotalScheduled()).isEqualTo(10L);
        assertThat(s.getUniqueClients()).isEqualTo(3L);
        assertThat(s.getRegisteredIncome()).isEqualByComparingTo(new BigDecimal("100.50"));
        assertThat(s.getCompletionRate()).isEqualTo(40.0);
    }

    @Test
    @DisplayName("getAppointmentsOverTime: rellena días sin datos con 0")
    void getAppointmentsOverTime_fillsGaps() {
        LocalDate[] range = new LocalDate[]{LocalDate.of(2025, 1, 1), LocalDate.of(2025, 1, 3)};
        List<Object[]> perDayRows = new ArrayList<>();
        perDayRows.add(new Object[]{LocalDate.of(2025, 1, 1), 2L});
        perDayRows.add(new Object[]{LocalDate.of(2025, 1, 3), 5L});
        when(appointmentRepository.countPerDayByCompanyAndDateBetween(eq(1L), any(), any(), eq(null)))
                .thenReturn(perDayRows);

        try (var mocked = org.mockito.Mockito.mockStatic(CompanyStatsService.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            mocked.when(() -> CompanyStatsService.dateRange(StatsPeriod.THIS_MONTH)).thenReturn(range);

            List<DailyCountDTO> list = service.getAppointmentsOverTime(1L, StatsPeriod.THIS_MONTH, null);

            assertThat(list).hasSize(3);
            assertThat(list.get(0).date()).isEqualTo(LocalDate.of(2025, 1, 1));
            assertThat(list.get(0).count()).isEqualTo(2L);
            assertThat(list.get(1).date()).isEqualTo(LocalDate.of(2025, 1, 2));
            assertThat(list.get(1).count()).isEqualTo(0L);
            assertThat(list.get(2).count()).isEqualTo(5L);
        }
    }

    @Test
    @DisplayName("getTopServices: mapea filas del repositorio")
    void getTopServices_mapsRows() {
        LocalDate[] range = new LocalDate[]{LocalDate.of(2025, 2, 1), LocalDate.of(2025, 2, 28)};
        List<Object[]> topRows = new ArrayList<>();
        topRows.add(new Object[]{10L, "Corte", 3L, new BigDecimal("50.00")});
        when(appointmentRepository.topServicesByCompanyAndDateBetween(eq(2L), any(), any(), eq(null)))
                .thenReturn(topRows);

        try (var mocked = org.mockito.Mockito.mockStatic(CompanyStatsService.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            mocked.when(() -> CompanyStatsService.dateRange(StatsPeriod.THIS_MONTH)).thenReturn(range);

            List<ServiceStatDTO> top = service.getTopServices(2L, StatsPeriod.THIS_MONTH, null, 5);

            assertThat(top).hasSize(1);
            assertThat(top.get(0).serviceId()).isEqualTo(10L);
            assertThat(top.get(0).serviceName()).isEqualTo("Corte");
            assertThat(top.get(0).appointmentCount()).isEqualTo(3L);
            assertThat(top.get(0).income()).isEqualByComparingTo(new BigDecimal("50.00"));
        }
    }

    @Test
    @DisplayName("getProfessionalPerformance: incluye rating promedio cuando el repo responde")
    void getProfessionalPerformance_includesRating() {
        LocalDate[] range = new LocalDate[]{LocalDate.of(2025, 3, 1), LocalDate.of(2025, 3, 31)};
        List<Object[]> perfRows = new ArrayList<>();
        perfRows.add(new Object[]{99L, "Ana", 5L, 1L, 0L});
        when(appointmentRepository.professionalPerformanceByCompanyAndDateBetween(eq(3L), any(), any(), eq(null)))
                .thenReturn(perfRows);
        when(ratingRepository.getAverageProfessionalRating(99L)).thenReturn(4.2);

        try (var mocked = org.mockito.Mockito.mockStatic(CompanyStatsService.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            mocked.when(() -> CompanyStatsService.dateRange(StatsPeriod.THIS_MONTH)).thenReturn(range);

            List<ProfessionalStatDTO> rows = service.getProfessionalPerformance(3L, StatsPeriod.THIS_MONTH, null);

            assertThat(rows).hasSize(1);
            assertThat(rows.get(0).professionalId()).isEqualTo(99L);
            assertThat(rows.get(0).professionalName()).isEqualTo("Ana");
            assertThat(rows.get(0).completedCount()).isEqualTo(5L);
            assertThat(rows.get(0).avgRating()).isEqualTo(4.2);
            verify(ratingRepository).getAverageProfessionalRating(99L);
        }
    }
}
